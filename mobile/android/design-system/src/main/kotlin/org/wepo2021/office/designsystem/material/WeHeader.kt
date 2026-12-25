package org.wepo2021.office.designsystem.material

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import org.wepo2021.office.designsystem.R
import org.wepo2021.office.designsystem.theme.WeTheme

/**
 * 顶部标题区折叠状态：由 [WeScreen] 的嵌套滚动连接驱动，[WeHeader] 读取。
 * progress：0 = 完全展开，1 = 完全折叠为一行紧凑标题栏。
 */
@Stable
class HeaderCollapseState {
    /** 折叠进度：0 = 完全展开，1 = 完全折叠。直接由滚动位移驱动（最初版本的跟手动画）。 */
    var progress by mutableFloatStateOf(0f)
        internal set

    /** 折叠行程（px）：由 WeHeader 按自身展开/收起高度登记。 */
    internal var rangePx: Float = 0f
    /** 页头完全展开 / 完全折叠时的总高度（px，含状态栏）：供纸面按当前页头高度平移。 */
    internal var expandedPx: Float = 0f
    internal var collapsedPx: Float = 0f
    /** 纸面布局顶部基准让出量（px = 状态栏 + 34dp），由 WeScreen 写入。 */
    internal var minTopPx: Float = 0f

    /**
     * 纸面当前整体下移量（px）：≥0。纸面底部因此会超出屏幕底部同样距离，
     * 需要贴屏幕底部固定的浮层（如详情页底部操作栏）应反向偏移该值，避免溢出屏幕底边。
     * getter 读取 [progress]（State），在布局阶段读取可随折叠实时更新。
     */
    val paperTopShiftPx: Float
        get() {
            val h = expandedPx + (collapsedPx - expandedPx) * progress
            return (h - minTopPx).coerceAtLeast(0f)
        }

    internal fun onScroll(consumedY: Float, availableY: Float) {
        if (rangePx <= 0f) return
        // Compose 滚动约定：consumedY < 0 为手指上滑（内容向下滚动）→ 折叠；> 0 为回滑 → 展开；
        // 列表已在顶部继续下拉（availableY > 0）时也允许把标题区拉回展开。
        val delta = when {
            consumedY != 0f -> -consumedY
            availableY > 0f -> -availableY
            else -> 0f
        }
        if (delta == 0f) return
        // 恢复最初版本：页头高度与手指滚动距离 1:1 对应，无阻尼放大、无弹簧延迟/回弹，手指停即停。
        val next = (progress + delta / rangePx).coerceIn(0f, 1f)
        if (next != progress) progress = next
    }
}

/** 由 WeScreen 提供给页头槽位；不在 WeScreen 内的 WeHeader 读取为 null（保持展开）。 */
val LocalHeaderCollapse = compositionLocalOf<HeaderCollapseState?> { null }

/**
 * 版画页头：压暗裁切的官网主视觉 + 沙金细网格 + 徽记水印 + 底部同心弧。
 * 标题区随页面上滑真实折叠（高度 160dp → 56/60dp，大标题上移淡出，顶部栏淡入紧凑小标题）；
 * collapse 默认读取 [WeScreen] 的滚动折叠进度，也可由调用方显式传入 0..1。
 */
@Composable
fun WeHeader(
    title: String,
    modifier: Modifier = Modifier,
    meta: String? = null,
    collapse: Float = LocalHeaderCollapse.current?.progress ?: 0f,
    compactHeight: Boolean = false,
    onBack: (() -> Unit)? = null,
    actions: (@Composable () -> Unit)? = null,
    brand: String = "维科办公",
    brandLatin: String = "WEPO",
) {
    val colors = WeTheme.colors
    val t = collapse.coerceIn(0f, 1f)
    // 恢复最初版本：折叠进度线性 1:1 跟随滚动位移，不做缓动/弹簧插值
    val eased = t
    val theme = androidx.compose.runtime.remember(title) { headerThemeFor(title) }
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val density = LocalDensity.current
    // 展开高度：常规 160dp / 双栏紧凑 92dp；折叠高度：只保留一行「返回/品牌 + 小标题 + 操作」
    val expandedBase: Dp = if (compactHeight) 92.dp else 160.dp
    val collapsedBase: Dp = when {
        compactHeight -> 34.dp
        onBack != null -> 60.dp
        else -> 56.dp
    }
    val headerHeight = statusTop + lerp(expandedBase, collapsedBase, eased)
    // 把折叠行程登记给 WeScreen 的滚动状态，让标题区高度与手指位移一一对应
    val collapseState = LocalHeaderCollapse.current
    SideEffect {
        if (collapseState != null) {
            val e = with(density) { (expandedBase + statusTop).toPx() }
            val c = with(density) { (collapsedBase + statusTop).toPx() }
            collapseState.expandedPx = e
            collapseState.collapsedPx = c
            collapseState.rangePx = (e - c).coerceAtLeast(1f)
        }
    }
    val titleSize = if (compactHeight) 19.sp else (30f - 8f * eased).sp
    val festival = LocalFestivalDecor.current
    // 大标题块：上移淡出；紧凑标题：折叠后半段淡入顶部栏；装饰：随折叠淡出（均随滚动线性变化）
    val largeAlpha = (1f - t / 0.78f).coerceIn(0f, 1f)
    val compactAlpha = ((t - 0.46f) / 0.54f).coerceIn(0f, 1f)
    val decorAlpha = (1f - t).coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(headerHeight)
            .clipToBounds()
            .background(colors.header),
    ) {
        // 页头装饰层：每页专属主题矢量画（深色渐变 + 主题光晕 + 斜向流光 + 点阵 + 同心轨道 + 专属徽记），折叠时整体淡出
        Box(
            Modifier
                .matchParentSize()
                .graphicsLayer { alpha = decorAlpha },
        ) {
            HeaderArtwork(theme = theme, modifier = Modifier.matchParentSize())

            // 节假日装饰：右上角小挂饰（图片或 HTML）+ 页头角标（文字或 HTML），仅这两处装饰区域允许 HTML。
            // 挂饰缩小并限制在页头右上角落，同时给标题/操作区预留右侧空间，滚动收起时淡出，避免遮挡原有内容。
            val htmlSlot = LocalHotHtmlSlot.current
            val hasDecoHtml = !festival.headerDecoHtml.isNullOrBlank() && htmlSlot != null
            val hasDecoImage = !hasDecoHtml && !festival.headerDecoUrl.isNullOrBlank()
            val decoVisible = (hasDecoHtml || hasDecoImage) && t < 0.6f
            if (decoVisible) {
                if (hasDecoHtml) {
                    // 挂饰 HTML 按 120dp 原始画布完整渲染（requiredSize 避免被子布局 72dp 约束压缩导致 WebView 视口过窄裁切），
                    // 再用 graphicsLayer 等比缩放到 72dp；贴右边缘留 0dp 偏移，灯笼等右侧元素不再被屏幕边缘切掉。
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = 0.dp, y = statusTop + 2.dp)
                            .size(72.dp)
                            .alpha((1f - t / 0.6f).coerceIn(0f, 1f)),
                    ) {
                        Box(
                            Modifier
                                .requiredSize(120.dp)
                                .graphicsLayer {
                                    scaleX = 0.6f
                                    scaleY = 0.6f
                                    transformOrigin = TransformOrigin(0f, 0f)
                                },
                        ) {
                            htmlSlot!!(festival.headerDecoHtml, null, Modifier.fillMaxSize(), false, false) {}
                        }
                    }
                } else {
                    WeAsyncImage(
                        url = festival.headerDecoUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = 4.dp, y = statusTop + 6.dp)
                            .size(72.dp)
                            .alpha(1f - t / 0.6f),
                    )
                }
            }
            val hasBadgeHtml = !festival.badgeHtml.isNullOrBlank() && htmlSlot != null
            if (hasBadgeHtml) {
                // 角标 HTML 画布固定 104px，内部胶囊可能略宽于画布：给 WebView 更宽的视口并让内容居中（center=true），
                // 溢出的左右两侧都能完整显示，不再被右侧视口裁掉。
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 2.dp, bottom = 8.dp)
                        .size(width = 140.dp, height = 44.dp),
                ) {
                    htmlSlot!!(festival.badgeHtml, null, Modifier.fillMaxSize(), false, true) {}
                }
            } else if (!festival.badgeText.isNullOrBlank()) {
                val accent = festival.accentColor
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 12.dp, bottom = 12.dp)
                        .shadow(6.dp, androidx.compose.foundation.shape.RoundedCornerShape(50))
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(50))
                        .background(accent ?: colors.sand)
                        .border(0.6.dp, Color.White.copy(alpha = 0.26f), androidx.compose.foundation.shape.RoundedCornerShape(50))
                        .padding(horizontal = 11.dp, vertical = 5.dp),
                ) {
                    WeText(
                        text = festival.badgeText,
                        style = WeTheme.type.caption1.copy(fontWeight = FontWeight.SemiBold),
                        color = if (accent != null) Color.White else colors.ink,
                        maxLines = 1,
                    )
                }
            }
        }

        val htmlSlotForRow = LocalHotHtmlSlot.current
        val hasDecoRow = (!festival.headerDecoHtml.isNullOrBlank() && htmlSlotForRow != null) ||
            (!festival.headerDecoUrl.isNullOrBlank() && festival.headerDecoHtml.isNullOrBlank())
        val hasBadgeRow = (!festival.badgeHtml.isNullOrBlank() && htmlSlotForRow != null) ||
            !festival.badgeText.isNullOrBlank()
        val endPad = when {
            hasBadgeRow -> 112.dp
            hasDecoRow -> 88.dp
            else -> 16.dp
        }
        val startPad = if (onBack != null) 12.dp else 16.dp
        // 双栏紧凑页头总高只有 92dp：顶部栏收窄为 32dp、贴边距 2dp，给下方大标题与 meta 留出独立空间，避免「消息」与「维科办公」重叠
        val topPad = when {
            compactHeight -> 2.dp
            onBack != null -> 8.dp
            else -> 6.dp
        }
        val barHeight = if (compactHeight) 32.dp else 44.dp

        // —— 顶部常驻栏：返回 / 品牌（折叠时淡出换成小标题）+ 操作按钮 ——
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = statusTop + topPad, start = startPad, end = endPad)
                .then(if (compactHeight) Modifier.height(barHeight) else Modifier.height(44.dp)),
        ) {
            if (onBack != null) {
                // 二级页：返回固定在最左，品牌标识移到最右，符合右手拇指与阅读习惯
                WeGlassBackButton(
                    label = "返回",
                    onClick = onBack,
                    tint = colors.headerInk,
                    onDark = true,
                )
                Box(
                    Modifier
                        .weight(1f)
                        .height(44.dp)
                        .padding(start = 8.dp, end = 6.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.graphicsLayer { alpha = compactAlpha },
                    ) {
                        Box(
                            Modifier
                                .width(3.dp)
                                .height(15.dp)
                                .clip(androidx.compose.foundation.shape.RoundedCornerShape(1.5.dp))
                                .background(theme.accentB),
                        )
                        Spacer(Modifier.width(7.dp))
                        WeText(
                            text = title,
                            style = WeTheme.type.headline.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 17.sp,
                                letterSpacing = 0.3.sp,
                            ),
                            color = colors.headerInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                actions?.invoke()
                if (actions != null) Spacer(Modifier.size(6.dp))
                HeaderBrand(brand, brandLatin)
            } else {
                Box(
                    Modifier
                        .weight(1f)
                        .height(barHeight),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    // 展开时显示品牌，折叠时品牌淡出、由左上小标题接管
                    Box(Modifier.graphicsLayer { alpha = 1f - compactAlpha }) {
                        HeaderBrand(brand, brandLatin)
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.graphicsLayer { alpha = compactAlpha },
                    ) {
                        Box(
                            Modifier
                                .width(3.dp)
                                .height(15.dp)
                                .clip(androidx.compose.foundation.shape.RoundedCornerShape(1.5.dp))
                                .background(theme.accentB),
                        )
                        Spacer(Modifier.width(7.dp))
                        WeText(
                            text = title,
                            style = WeTheme.type.headline.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 17.sp,
                                letterSpacing = 0.3.sp,
                            ),
                            color = colors.headerInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                actions?.invoke()
            }
        }

        // —— 大标题块：贴底，随上滑上移并淡出 ——
        if (largeAlpha > 0.01f) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(start = startPad + 2.dp, end = endPad, bottom = if (compactHeight) 6.dp else 14.dp)
                    .graphicsLayer {
                        alpha = largeAlpha
                        translationY = -10.dp.toPx() * eased
                    },
            ) {
                // 新版大标题结构：常规页显示「主题色短线 + 英文索引小标」，下方为加粗大标题与 meta；
                // 双栏紧凑页头（平板横屏/宽屏分栏）高度只有 92dp，省略 kicker 行并收紧行距，避免标题与顶部栏/其他文字重叠
                if (!compactHeight) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .width(20.dp)
                                .height(2.dp)
                                .clip(androidx.compose.foundation.shape.RoundedCornerShape(1.dp))
                                .background(theme.accentB),
                        )
                        Spacer(Modifier.width(7.dp))
                        WeText(
                            text = theme.kicker,
                            style = WeTheme.type.caption2.copy(
                                letterSpacing = 2.2.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = theme.accentB.copy(alpha = 0.95f),
                            maxLines = 1,
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                }
                WeText(
                    text = title,
                    style = WeTheme.type.largeTitle.copy(
                        fontSize = titleSize,
                        lineHeight = (titleSize.value * if (compactHeight) 1.1f else 1.18f).sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = if (compactHeight) 0.3.sp else 0.6.sp,
                    ),
                    color = colors.headerInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!meta.isNullOrBlank()) {
                    Spacer(Modifier.height(if (compactHeight) 1.dp else 5.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(4.dp)
                                .clip(androidx.compose.foundation.shape.CircleShape)
                                .background(theme.accentB.copy(alpha = 0.9f)),
                        )
                        Spacer(Modifier.width(6.dp))
                        WeText(
                            text = meta,
                            style = if (compactHeight) {
                                WeTheme.type.caption2.copy(letterSpacing = 0.2.sp, fontSize = 10.5.sp, lineHeight = 13.sp)
                            } else {
                                WeTheme.type.caption1.copy(letterSpacing = 0.4.sp)
                            },
                            color = colors.headerInk.copy(alpha = if (compactHeight) 0.82f else 0.86f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/** 维科生态协会官方 Logo（透明底 PNG，含徽记与 WEPO 字标），用于关于页、加载页等品牌展示。 */
@Composable
fun WeOfficialLogo(size: Dp = 48.dp, modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(R.drawable.wepo_logo),
        contentDescription = "维科生态协会 WEPO",
        contentScale = ContentScale.Fit,
        modifier = modifier.size(size),
    )
}

@Composable
private fun HeaderBrand(brand: String, brandLatin: String) {
    val colors = WeTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        Image(
            painter = painterResource(R.drawable.wepo_logo),
            contentDescription = null,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.size(8.dp))
        WeText(
            text = brand,
            style = WeTheme.type.footnote.copy(letterSpacing = 1.2.sp),
            color = colors.headerInk.copy(alpha = 0.95f),
        )
        Spacer(Modifier.size(6.dp))
        WeText(
            text = brandLatin,
            style = WeTheme.type.caption2.copy(letterSpacing = 2.4.sp),
            color = colors.headerInk.copy(alpha = 0.55f),
        )
    }
}

@Composable
private fun rememberGrainBrushValue(): Unit = Unit

/** 页头折叠进度：0 展开，1 折叠。 */
@Composable
fun headerCollapseFrom(firstVisibleItemIndex: Int, firstVisibleItemScrollOffset: Int): Float {
    val raw = if (firstVisibleItemIndex > 0) 1f else (firstVisibleItemScrollOffset / 180f)
    return raw.coerceIn(0f, 1f)
}

/** 页头右侧的图标按钮，自带 44dp 热区。 */
@Composable
fun WeHeaderAction(
    label: String,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    WeIconButton(label = label, onClick = onClick, content = content)
}

/** 分节标题：小字号、加字距、右侧可带操作。 */
@Composable
fun WeSectionLabel(
    text: String,
    modifier: Modifier = Modifier,
    trailing: String? = null,
    onTrailingClick: (() -> Unit)? = null,
) {
    val colors = WeTheme.colors
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        WeText(
            text = text,
            style = WeTheme.type.caption1.copy(letterSpacing = 1.4.sp),
            color = colors.ink2,
        )
        if (trailing != null) {
            WeText(
                text = trailing,
                style = WeTheme.type.caption1,
                color = colors.ink3,
                modifier = if (onTrailingClick != null) {
                    Modifier.pressable(onClick = onTrailingClick)
                } else {
                    Modifier
                },
            )
        }
    }
}
