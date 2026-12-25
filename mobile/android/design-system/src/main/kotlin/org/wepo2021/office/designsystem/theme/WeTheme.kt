package org.wepo2021.office.designsystem.theme

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.OverscrollEffect
import androidx.compose.foundation.OverscrollFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import org.wepo2021.office.designsystem.i18n.EnStrings
import org.wepo2021.office.designsystem.i18n.LocalStrings
import org.wepo2021.office.designsystem.i18n.WeLang
import org.wepo2021.office.designsystem.i18n.ZhStrings
import org.wepo2021.office.designsystem.token.WeColors
import org.wepo2021.office.designsystem.token.WeDecor
import org.wepo2021.office.designsystem.token.WeLightColors
import org.wepo2021.office.designsystem.token.WeMotion
import org.wepo2021.office.designsystem.token.WeTypography
import org.wepo2021.office.designsystem.token.WeType

val LocalWeColors = staticCompositionLocalOf { WeLightColors }
val LocalWeType = staticCompositionLocalOf { WeType }
val LocalWeMotion = staticCompositionLocalOf { WeMotion(reduceMotion = false) }
val LocalWeDecor = staticCompositionLocalOf { WeDecor() }

object WeTheme {
    val colors: WeColors
        @Composable @ReadOnlyComposable get() = LocalWeColors.current

    val type: WeTypography
        @Composable @ReadOnlyComposable get() = LocalWeType.current

    val motion: WeMotion
        @Composable @ReadOnlyComposable get() = LocalWeMotion.current

    val decor: WeDecor
        @Composable @ReadOnlyComposable get() = LocalWeDecor.current
}

/**
 * 关闭列表边缘的拉伸回弹（Stretch overscroll）：
 * 页面滚到底时继续下滑，内容不再被拉伸/回弹抖动。
 */
private object NoOverscrollEffect : OverscrollEffect {
    override val isInProgress: Boolean get() = false

    override fun applyToScroll(
        delta: Offset,
        source: NestedScrollSource,
        performScroll: (Offset) -> Offset,
    ): Offset = performScroll(delta)

    override suspend fun applyToFling(
        velocity: Velocity,
        performFling: suspend (Velocity) -> Velocity,
    ) {
        performFling(velocity)
    }
}

private object NoOverscrollFactory : OverscrollFactory {
    override fun createOverscrollEffect(): OverscrollEffect = NoOverscrollEffect

    override fun hashCode(): Int = 0

    override fun equals(other: Any?): Boolean = other === this
}

/**
 * 应用主题。只提供维科自己的 token，不套 Material 配色与组件外观。
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun WeTheme(
    colors: WeColors,
    reduceMotion: Boolean = false,
    decor: WeDecor = WeDecor(),
    language: WeLang = WeLang.Zh,
    content: @Composable () -> Unit,
) {
    // 缓存 Motion/Decor/Strings 实例：避免主题重组时给整个子树提供新对象导致全局重复组合
    val motion = remember(reduceMotion) { WeMotion(reduceMotion = reduceMotion) }
    val decorState = remember(decor) { decor }
    val strings = remember(language) { if (language == WeLang.En) EnStrings else ZhStrings }
    // 全局按压反馈：浅色底叠 8.5% 黑、深色底叠 10% 白，点按时元素变深/变亮一次，无涟漪、无动画层
    val pressIndication = remember(colors.isDark) {
        org.wepo2021.office.designsystem.material.WePressIndication(
            color = if (colors.isDark) {
                androidx.compose.ui.graphics.Color.White.copy(alpha = 0.10f)
            } else {
                androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.085f)
            },
        )
    }
    CompositionLocalProvider(
        LocalIndication provides pressIndication,
        LocalWeColors provides colors,
        LocalWeType provides WeType,
        LocalWeMotion provides motion,
        LocalWeDecor provides decorState,
        LocalStrings provides strings,
        LocalOverscrollFactory provides NoOverscrollFactory,
        content = content,
    )
}
