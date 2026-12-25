package org.wepo2021.office.feature.messages

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.wepo2021.office.designsystem.material.WeText
import org.wepo2021.office.designsystem.theme.WeTheme
import org.wepo2021.office.designsystem.token.WeRadius

/** AI 助手头像：墨绿圆底 + 砂金细环 + 清晰的双字母「AI」，在会话列表与聊天页头统一使用。 */
@Composable
internal fun AiAvatar(size: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier) {
    val colors = WeTheme.colors
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(colors.header)
            .border(1.2.dp, colors.sand.copy(alpha = 0.75f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        WeText(
            text = "AI",
            style = WeTheme.type.headline.copy(
                fontSize = (size.value * 0.36f).sp,
                lineHeight = (size.value * 0.44f).sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 0.5.sp,
            ),
            color = colors.headerInk,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/** AI 思考/加载动画：三个依次呼吸放大的圆点，用于标题“正在思考”和流式气泡占位。 */
@Composable
internal fun AiThinkingDots(
    color: Color,
    modifier: Modifier = Modifier,
    dotSize: Dp = 5.dp,
) {
    val transition = rememberInfiniteTransition(label = "aiThinkingDots")
    Row(
        modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        repeat(3) { index ->
            val alpha by transition.animateFloat(
                initialValue = 0.25f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 520, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse,
                    initialStartOffset = StartOffset(index * 150),
                ),
                label = "aiDotAlpha$index",
            )
            val scale by transition.animateFloat(
                initialValue = 0.72f,
                targetValue = 1.15f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 520, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse,
                    initialStartOffset = StartOffset(index * 150),
                ),
                label = "aiDotScale$index",
            )
            Box(
                Modifier
                    .size(dotSize)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        this.alpha = alpha
                    }
                    .clip(CircleShape)
                    .background(color),
            )
        }
    }
}

/** 流式输出中的闪烁光标，紧跟在生成文本之后。 */
@Composable
internal fun AiTypingCursor(color: Color, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "aiTypingCursor")
    val alpha by transition.animateFloat(
        initialValue = 0.12f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 460, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "aiCursorAlpha",
    )
    Box(
        modifier
            .size(width = 3.dp, height = 14.dp)
            .graphicsLayer { this.alpha = alpha }
            .clip(RoundedCornerShape(1.5.dp))
            .background(color),
    )
}

/** AI 助手身份徽标：会话列表、聊天标题、AI 消息气泡旁统一显示。 */
@Composable
internal fun AiBadge(modifier: Modifier = Modifier) {
    val colors = WeTheme.colors
    Row(
        modifier
            .clip(RoundedCornerShape(WeRadius.r8))
            .background(colors.header)
            .padding(horizontal = 5.dp, vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WeText(
            text = "AI",
            style = WeTheme.type.caption2.copy(fontWeight = FontWeight.Black, letterSpacing = 0.3.sp),
            color = colors.headerInk,
            maxLines = 1,
        )
    }
}

/* ------------------------------ Markdown 渲染 ------------------------------ */

private sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class Code(val lang: String, val code: String) : MdBlock
    data class Quote(val text: String) : MdBlock
    data class ListBlock(val ordered: Boolean, val items: List<String>) : MdBlock
    data class Table(val header: List<String>, val rows: List<List<String>>) : MdBlock
    data object Divider : MdBlock
}

private data class MdPalette(
    val ink: Color,
    val muted: Color,
    val link: Color,
    val inlineCodeBg: Color,
    val inlineCodeInk: Color,
    val codeBg: Color,
    val codeBorder: Color,
    val quoteBg: Color,
    val quoteBar: Color,
    val tableBorder: Color,
    val tableHeaderBg: Color,
)

private val bulletLine = Regex("^[-*+•]\\s+(.*)")
private val orderedLine = Regex("^(\\d+)[.、)]\\s+(.*)")
private val headingLine = Regex("^#{1,6}\\s+.*")
private val dividerLine = Regex("^(---+|___+|\\*\\*\\*+)$")
private val tableSeparator = Regex("^\\s*\\|?\\s*:?-{2,}:?\\s*(\\|\\s*:?-{2,}:?\\s*)+\\|?\\s*$")

private fun splitTableRow(line: String): List<String> =
    line.trim().trim('|').split('|').map { it.trim() }

private fun parseMarkdown(source: String): List<MdBlock> {
    val lines = source.replace("\r\n", "\n").replace('\r', '\n').split('\n')
    val blocks = mutableListOf<MdBlock>()
    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trim()
        if (trimmed.isEmpty()) {
            i++
            continue
        }
        // 代码块 ```
        if (trimmed.startsWith("```")) {
            val lang = trimmed.removePrefix("```").trim()
            i++
            val code = StringBuilder()
            while (i < lines.size && !lines[i].trim().startsWith("```")) {
                if (code.isNotEmpty()) code.append('\n')
                code.append(lines[i])
                i++
            }
            if (i < lines.size) i++
            blocks.add(MdBlock.Code(lang, code.toString().trimEnd()))
            continue
        }
        // 标题
        if (headingLine.matches(trimmed)) {
            val level = trimmed.takeWhile { it == '#' }.length.coerceIn(1, 6)
            blocks.add(MdBlock.Heading(level, trimmed.drop(level).trim()))
            i++
            continue
        }
        // 分割线
        if (dividerLine.matches(trimmed)) {
            blocks.add(MdBlock.Divider)
            i++
            continue
        }
        // 引用
        if (trimmed.startsWith(">")) {
            val quote = mutableListOf<String>()
            while (i < lines.size && lines[i].trim().startsWith(">")) {
                quote.add(lines[i].trim().removePrefix(">").trim())
                i++
            }
            blocks.add(MdBlock.Quote(quote.joinToString("\n")))
            continue
        }
        // 表格
        if (trimmed.contains("|") && i + 1 < lines.size && tableSeparator.matches(lines[i + 1].trim())) {
            val header = splitTableRow(trimmed)
            i += 2
            val rows = mutableListOf<List<String>>()
            while (i < lines.size && lines[i].isNotBlank() && lines[i].contains("|")) {
                rows.add(splitTableRow(lines[i]))
                i++
            }
            blocks.add(MdBlock.Table(header, rows))
            continue
        }
        // 有序 / 无序列表
        val bullet = bulletLine.find(trimmed)
        val ordered = orderedLine.find(trimmed)
        if (bullet != null || ordered != null) {
            val isOrdered = ordered != null
            val items = mutableListOf<String>()
            while (i < lines.size) {
                val t = lines[i].trim()
                if (t.isEmpty()) break
                val mb = bulletLine.find(t)
                val mo = orderedLine.find(t)
                if (isOrdered && mo != null) {
                    items.add(mo.groupValues[2])
                    i++
                } else if (!isOrdered && mb != null) {
                    items.add(mb.groupValues[1])
                    i++
                } else if (items.isNotEmpty() && (lines[i].startsWith("  ") || lines[i].startsWith("\t")) && mb == null && mo == null) {
                    items[items.lastIndex] = items.last() + "\n" + t
                    i++
                } else {
                    break
                }
            }
            blocks.add(MdBlock.ListBlock(isOrdered, items))
            continue
        }
        // 普通段落（合并连续行）
        val paragraph = mutableListOf<String>()
        while (i < lines.size) {
            val t = lines[i].trim()
            if (t.isEmpty()) break
            if (paragraph.isNotEmpty() && (t.startsWith("```") || headingLine.matches(t) || t.startsWith(">") ||
                    bulletLine.containsMatchIn(t) || orderedLine.containsMatchIn(t) || dividerLine.matches(t))
            ) {
                break
            }
            paragraph.add(lines[i].trimEnd())
            i++
        }
        if (paragraph.isNotEmpty()) blocks.add(MdBlock.Paragraph(paragraph.joinToString("\n")))
    }
    return blocks
}

private fun parseInline(text: String, palette: MdPalette): AnnotatedString = buildAnnotatedString {
    appendInline(text, palette)
}

private fun AnnotatedString.Builder.appendInline(text: String, palette: MdPalette) {
    val buffer = StringBuilder()
    fun flush() {
        if (buffer.isNotEmpty()) {
            append(buffer.toString())
            buffer.clear()
        }
    }
    var i = 0
    while (i < text.length) {
        val c = text[i]
        // 行内代码
        if (c == '`') {
            val end = text.indexOf('`', i + 1)
            if (end > i + 1) {
                flush()
                withStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        background = palette.inlineCodeBg,
                        color = palette.inlineCodeInk,
                    ),
                ) { append(text.substring(i + 1, end)) }
                i = end + 1
                continue
            }
        }
        // 粗斜体 ***
        if (text.startsWith("***", i)) {
            val end = text.indexOf("***", i + 3)
            if (end > i + 3) {
                flush()
                withStyle(SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic)) {
                    append(parseInline(text.substring(i + 3, end), palette))
                }
                i = end + 3
                continue
            }
        }
        // 粗体 ** / __
        if (text.startsWith("**", i) || text.startsWith("__", i)) {
            val marker = text.substring(i, i + 2)
            val end = text.indexOf(marker, i + 2)
            if (end > i + 2) {
                flush()
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                    append(parseInline(text.substring(i + 2, end), palette))
                }
                i = end + 2
                continue
            }
        }
        // 删除线 ~~
        if (text.startsWith("~~", i)) {
            val end = text.indexOf("~~", i + 2)
            if (end > i + 2) {
                flush()
                withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough, color = palette.muted)) {
                    append(parseInline(text.substring(i + 2, end), palette))
                }
                i = end + 2
                continue
            }
        }
        // 斜体 *text* / _text_
        if ((c == '*' || c == '_') && i + 1 < text.length && !text[i + 1].isWhitespace()) {
            val end = text.indexOf(c, i + 1)
            if (end > i + 1 && !text[end - 1].isWhitespace()) {
                flush()
                withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                    append(parseInline(text.substring(i + 1, end), palette))
                }
                i = end + 1
                continue
            }
        }
        // 链接 [文字](url)
        if (c == '[') {
            val close = text.indexOf(']', i + 1)
            if (close > i + 1 && close + 1 < text.length && text[close + 1] == '(') {
                val end = text.indexOf(')', close + 2)
                if (end > close + 2) {
                    val label = text.substring(i + 1, close)
                    val url = text.substring(close + 2, end).trim()
                    if (url.startsWith("http://") || url.startsWith("https://")) {
                        flush()
                        withLink(
                            LinkAnnotation.Url(
                                url = url,
                                styles = TextLinkStyles(
                                    style = SpanStyle(color = palette.link, textDecoration = TextDecoration.Underline),
                                ),
                            ),
                        ) {
                            append(parseInline(label, palette))
                        }
                        i = end + 1
                        continue
                    }
                }
            }
        }
        // 裸链接 http(s):// 自动识别为可点击
        if (c == 'h' && (text.startsWith("http://", i) || text.startsWith("https://", i))) {
            var end = i
            while (end < text.length && !text[end].isWhitespace() && text[end] !in "，。；、！？）】」" ) end++
            val url = text.substring(i, end).trimEnd('.', ',', ';', ')')
            if (url.length > 10) {
                flush()
                withLink(
                    LinkAnnotation.Url(
                        url = url,
                        styles = TextLinkStyles(
                            style = SpanStyle(color = palette.link, textDecoration = TextDecoration.Underline),
                        ),
                    ),
                ) { append(url) }
                i = i + url.length
                continue
            }
        }
        buffer.append(c)
        i++
    }
    flush()
}

/**
 * AI 对话 Markdown 渲染：支持标题、段落、加粗/斜体/删除线、行内代码、
 * 代码块（横向滚动）、引用块、有序/无序列表、表格（横向滚动）、分割线与可点击链接。
 */
@Composable
internal fun MarkdownText(
    markdown: String,
    textColor: Color,
    modifier: Modifier = Modifier,
    baseStyle: TextStyle = WeTheme.type.body,
) {
    val colors = WeTheme.colors
    val blocks = remember(markdown) { parseMarkdown(markdown) }
    val palette = remember(textColor, colors) {
        MdPalette(
            ink = textColor,
            muted = colors.ink3,
            link = colors.accent,
            inlineCodeBg = colors.surfaceSunken,
            inlineCodeInk = colors.ink,
            codeBg = colors.surfaceSunken,
            codeBorder = colors.line,
            quoteBg = colors.surfaceSunken.copy(alpha = 0.6f),
            quoteBar = colors.accent,
            tableBorder = colors.line,
            tableHeaderBg = colors.surfaceSunken,
        )
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        blocks.forEach { block ->
            when (block) {
                is MdBlock.Heading -> {
                    val style = when (block.level) {
                        1 -> WeTheme.type.title3.copy(fontWeight = FontWeight.Bold)
                        2 -> WeTheme.type.headline.copy(fontWeight = FontWeight.Bold)
                        3 -> WeTheme.type.callout.copy(fontWeight = FontWeight.Bold)
                        else -> WeTheme.type.subhead.copy(fontWeight = FontWeight.Bold)
                    }.copy(color = textColor)
                    BasicText(text = parseInline(block.text, palette), style = style)
                }
                is MdBlock.Paragraph -> {
                    BasicText(
                        text = parseInline(block.text, palette),
                        style = baseStyle.copy(color = textColor),
                    )
                }
                is MdBlock.Code -> {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(WeRadius.r10))
                            .background(palette.codeBg)
                            .border(1.dp, palette.codeBorder, RoundedCornerShape(WeRadius.r10)),
                    ) {
                        if (block.lang.isNotBlank()) {
                            BasicText(
                                text = block.lang,
                                modifier = Modifier.padding(start = 10.dp, top = 6.dp, end = 10.dp),
                                style = TextStyle(color = palette.muted, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold),
                            )
                        }
                        Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(10.dp)) {
                            BasicText(
                                text = block.code.ifBlank { " " },
                                style = TextStyle(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.5.sp,
                                    lineHeight = 18.sp,
                                    color = textColor,
                                ),
                            )
                        }
                    }
                }
                is MdBlock.Quote -> {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min)
                            .clip(RoundedCornerShape(WeRadius.r8))
                            .background(palette.quoteBg),
                    ) {
                        Box(
                            Modifier
                                .width(3.dp)
                                .fillMaxHeight()
                                .background(palette.quoteBar),
                        )
                        BasicText(
                            text = parseInline(block.text, palette),
                            modifier = Modifier
                                .weight(1f)
                                .padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                            style = baseStyle.copy(color = palette.muted),
                        )
                    }
                }
                is MdBlock.ListBlock -> {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        block.items.forEachIndexed { index, item ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                                Box(Modifier.widthIn(min = 20.dp).padding(top = 1.dp)) {
                                    BasicText(
                                        text = if (block.ordered) "${index + 1}." else "•",
                                        style = baseStyle.copy(color = palette.muted, fontWeight = FontWeight.Bold),
                                    )
                                }
                                BasicText(
                                    text = parseInline(item, palette),
                                    modifier = Modifier.weight(1f),
                                    style = baseStyle.copy(color = textColor),
                                )
                            }
                        }
                    }
                }
                is MdBlock.Table -> {
                    val scroll = rememberScrollState()
                    Column(
                        Modifier
                            .horizontalScroll(scroll)
                            .clip(RoundedCornerShape(WeRadius.r8))
                            .border(1.dp, palette.tableBorder, RoundedCornerShape(WeRadius.r8)),
                    ) {
                        Row(Modifier.background(palette.tableHeaderBg)) {
                            block.header.forEach { cell ->
                                Box(Modifier.widthIn(min = 84.dp).padding(horizontal = 10.dp, vertical = 7.dp)) {
                                    BasicText(
                                        text = parseInline(cell, palette),
                                        style = WeTheme.type.caption1.copy(color = textColor, fontWeight = FontWeight.Bold),
                                    )
                                }
                            }
                        }
                        block.rows.forEach { row ->
                            Box(Modifier.fillMaxWidth().height(1.dp).background(palette.tableBorder))
                            Row {
                                row.forEach { cell ->
                                    Box(Modifier.widthIn(min = 84.dp).padding(horizontal = 10.dp, vertical = 7.dp)) {
                                        BasicText(
                                            text = parseInline(cell, palette),
                                            style = WeTheme.type.caption1.copy(color = textColor),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                MdBlock.Divider -> {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(palette.tableBorder))
                }
            }
        }
    }
}
