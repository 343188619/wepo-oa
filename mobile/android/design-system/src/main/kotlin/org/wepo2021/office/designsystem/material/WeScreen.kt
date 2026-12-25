package org.wepo2021.office.designsystem.material

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.wepo2021.office.designsystem.theme.WeTheme
import org.wepo2021.office.designsystem.token.WeRadius
import org.wepo2021.office.designsystem.token.WeSpace

/**
 * 整屏画框：墨绿画布 + 四周留 10dp 的米白纸，纸上双道沙金细线（1dp @62%、内衬 4dp @26%）。
 * 页头由调用方传进来，纸面承接其余全部内容。
 * 页面内容上滑时，通过嵌套滚动把折叠进度传给页头槽位里的 [WeHeader]；
 * 纸面高度保持恒定、只随折叠进度做绘制层平移（不逐帧重排内容列表），
 * 因此所有 WeScreen + WeHeader 页面都能流畅地「顶部标题区随滚动收起 / 回滑展开」。
 */
@Composable
fun WeScreen(
    modifier: Modifier = Modifier,
    header: (@Composable () -> Unit)? = null,
    paperShape: Shape = PaperShape,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = WeTheme.colors
    val decor = WeTheme.decor

    val festival = LocalFestivalDecor.current
    val density = LocalDensity.current
    val collapseState = remember { HeaderCollapseState() }
    val nestedConnection = remember(collapseState) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                collapseState.onScroll(consumed.y, available.y)
                return Offset.Zero
            }
        }
    }
    // 折叠动画恢复最初版本：页头进度直接由滚动位移 1:1 驱动（无弹簧动画、无阻尼延迟），
    // 手指滑动多少页头就收起多少，回滑立即展开，干脆跟手。
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    // 纸面底部额外让出系统导航栏（手势条）高度，保证所有页面滚动到底时最后一项完整可见、不被导航条遮挡
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val minTopPad: Dp = statusTop + 34.dp
    val minTopPx = with(density) { minTopPad.toPx() }
    // 供纸面内需要「贴屏幕底部固定」的内容（如审批详情操作栏）反向抵消纸面下移量
    collapseState.minTopPx = minTopPx
    Box(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .background(colors.canvas)
            .nestedScroll(nestedConnection),
    ) {
        // 节假日/活动装饰背景：远程下发的背景图铺在画布底层，纸张面板与页头保持可读
        if (!festival.backgroundUrl.isNullOrBlank() && decor.pictures) {
            WeAsyncImage(
                url = festival.backgroundUrl,
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier
                    .matchParentSize()
                    .then(
                        Modifier.alpha(festival.backgroundOpacity.coerceIn(0.05f, 0.85f)),
                    ),
            )
            festival.accentColor?.let { accent ->
                Box(
                    Modifier
                        .matchParentSize()
                        .background(accent.copy(alpha = 0.07f)),
                )
            }
        }
        WePaperPanel(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    top = minTopPad,
                    start = WeSpace.frame,
                    end = WeSpace.frame,
                    bottom = WeSpace.frame + navBottom,
                )
                .graphicsLayer {
                    // 纸面顶部位置 = 当前页头高度（展开 E → 折叠 C），保持恒定高度仅平移绘制
                    translationY = collapseState.paperTopShiftPx
                },
            shape = paperShape,
        ) {
            // 纸面内容同样可读取折叠状态（只读）：底部固定浮层据此抵消纸面下移量
            CompositionLocalProvider(LocalHeaderCollapse provides collapseState) {
                content()
            }
        }
        if (header != null) {
            Box(Modifier.align(Alignment.TopStart).fillMaxSize()) {
                CompositionLocalProvider(LocalHeaderCollapse provides collapseState) {
                    header()
                }
            }
        }
    }
}

val PaperShape: Shape = androidx.compose.foundation.shape.RoundedCornerShape(
    topStart = WeRadius.r12,
    topEnd = WeRadius.r12,
    bottomStart = WeRadius.r12,
    bottomEnd = WeRadius.r12,
)

@Composable
fun WePaperPanel(
    modifier: Modifier = Modifier,
    shape: Shape = PaperShape,
    radius: Dp = WeRadius.r12,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = WeTheme.colors
    Box(
        modifier = modifier
            .clip(shape)
            .drawBehind {
                drawRoundRect(color = colors.page)
                val r = CornerRadius(radius.toPx(), radius.toPx())
                // 外圈沙金细线
                drawRoundRect(
                    color = colors.sand.copy(alpha = 0.78f),
                    topLeft = Offset(0.5f, 0.5f),
                    size = Size(size.width - 1f, size.height - 1f),
                    cornerRadius = r,
                    style = Stroke(width = 1f),
                )
                // 内衬 4dp 的第二道
                val inset = 4.dp.toPx()
                drawRoundRect(
                    color = colors.sand.copy(alpha = 0.38f),
                    topLeft = Offset(inset, inset),
                    size = Size(size.width - inset * 2, size.height - inset * 2),
                    cornerRadius = CornerRadius((radius.toPx() - inset).coerceAtLeast(0f)),
                    style = Stroke(width = 1f),
                )
            },
    ) {
        content()
    }
}

/** 详情页 8dp 内框，只在需要「画框里的画框」时使用。 */
@Composable
fun WeInnerFrame(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = WeTheme.colors
    Box(
        modifier = modifier.drawBehind {
            val inset = 8.dp.toPx()
            drawRoundRect(
                color = colors.sand.copy(alpha = 0.55f),
                topLeft = Offset(inset, inset),
                size = Size(size.width - inset * 2, size.height - inset * 2),
                cornerRadius = CornerRadius(WeRadius.r8.toPx()),
                style = Stroke(width = 1f),
            )
        },
    ) {
        content()
    }
}

/** 无画框的普通页面底（用于浮层、侧栏内部）。 */
@Composable
fun WePlainSurface(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .background(WeTheme.colors.page, RectangleShape),
        content = content,
    )
}
