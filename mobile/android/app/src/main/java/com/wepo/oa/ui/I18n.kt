package com.wepo.oa.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

/**
 * 轻量应用内国际化。
 *
 * 现有 Compose 页面以中文作为源文案，词典提供英文映射。动态内容只有命中 UI 词条时才翻译；
 * 聊天正文、姓名等业务内容通过 localize=false 明确跳过。
 */
object I18n {
    const val CHINESE = "zh"
    const val ENGLISH = "en"

    var language by mutableIntStateOf(0)
        private set
    var revision by mutableIntStateOf(0)
        private set

    val isEnglish: Boolean get() = language == 1
    val code: String get() = if (isEnglish) ENGLISH else CHINESE
    val locale: Locale get() = if (isEnglish) Locale.US else Locale.SIMPLIFIED_CHINESE

    fun setLanguage(code: String) {
        val next = if (code == ENGLISH) 1 else 0
        if (next == language) return
        language = next
        revision += 1
    }

    fun tr(source: String?): String {
        if (source.isNullOrEmpty() || !isEnglish) return source.orEmpty()
        return I18nDictionary.translate(source)
    }
}

@Composable
fun t(source: String?): String {
    // 读取 revision，确保语言切换时所有调用方重新组合。
    I18n.revision
    return I18n.tr(source)
}
