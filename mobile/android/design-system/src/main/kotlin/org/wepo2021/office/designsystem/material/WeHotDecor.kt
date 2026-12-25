package org.wepo2021.office.designsystem.material

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

/**
 * 全局节假日/活动装饰（由远程热更新配置下发，经 CompositionLocal 注入所有页面）。
 * - backgroundUrl：所有页面画布背景的节日背景图；
 * - headerDecoUrl / headerDecoHtml：页头右侧挂饰（图片或 HTML，仅挂饰区域允许 HTML）；
 * - badgeText / badgeHtml：页头角标（文字或 HTML，仅角标区域允许 HTML）；
 * - accentColor：主题点缀色（用于局部强调）。
 */
data class FestivalDecor(
    val backgroundUrl: String? = null,
    val backgroundOpacity: Float = 0.35f,
    val headerDecoUrl: String? = null,
    val headerDecoHtml: String? = null,
    val badgeText: String? = null,
    val badgeHtml: String? = null,
    val accentColor: Color? = null,
)

val LocalFestivalDecor = compositionLocalOf { FestivalDecor() }

/** 聊天背景（远程配置）：全局图片 + 按会话覆盖 + 压暗系数 + 全局/按会话 HTML 背景。 */
data class ChatBackdrop(
    val url: String? = null,
    val dim: Float = 0.12f,
    val perConversation: Map<String, String> = emptyMap(),
    val html: String? = null,
    val htmlUrl: String? = null,
    val perConversationHtml: Map<String, String> = emptyMap(),
) {
    fun urlFor(conversationId: String?): String? =
        conversationId?.let { perConversation[it] }?.takeIf { it.isNotBlank() }
            ?: url?.takeIf { it.isNotBlank() }

    /** 返回 (inlineHtml, htmlUrl)；按会话覆盖优先，其次全局 HTML。 */
    fun htmlFor(conversationId: String?): Pair<String?, String?>? {
        val scoped = conversationId?.let { perConversationHtml[it] }?.takeIf { it.isNotBlank() }
        if (scoped != null) {
            return if (scoped.startsWith("http://", true) || scoped.startsWith("https://", true) || scoped.startsWith("/")) {
                null to scoped
            } else {
                scoped to null
            }
        }
        val inline = html?.takeIf { it.isNotBlank() }
        val remote = htmlUrl?.takeIf { it.isNotBlank() }
        return if (inline != null || remote != null) inline to remote else null
    }
}

val LocalChatBackdrop = compositionLocalOf { ChatBackdrop() }

/**
 * 指定区域（横幅、弹窗内容、挂饰/角标、聊天背景）的 HTML 渲染槽：
 * 由导航层注入 WebView 实现，design-system / feature 模块只声明插槽位置，不直接依赖 WebView。
 * 参数依次为：内联 HTML、远程 HTML 地址、Modifier、是否响应点击、内容是否在视口内居中（角标用）。
 */
val LocalHotHtmlSlot = compositionLocalOf<(@Composable (html: String?, htmlUrl: String?, modifier: Modifier, interactive: Boolean, center: Boolean, onLink: (String) -> Unit) -> Unit)?> { null }

/** 聊天界面内横幅槽：由导航层注入（仅聊天横幅区域使用 HTML/原生渲染）。 */
val LocalChatBannerSlot = compositionLocalOf<(@Composable () -> Unit)?> { null }
