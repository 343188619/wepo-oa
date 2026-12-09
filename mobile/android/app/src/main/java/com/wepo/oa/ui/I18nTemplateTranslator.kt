package com.wepo.oa.ui

/** Matches rendered Chinese templates while leaving runtime values in their original positions. */
object I18nTemplateTranslator {
    private data class Part(val literal: String, val slot: Int?)
    private val regexCache = java.util.concurrent.ConcurrentHashMap<String, Regex>()

    fun translate(source: String, templates: List<Pair<String, String>>): String? {
        for ((zh, en) in templates) {
            val match = runCatching {
                val regex = regexCache.getOrPut(zh) { compile(zh) }
                regex.matchEntire(source)
            }.getOrNull() ?: continue
            val values = match.groupValues.drop(1)
            return runCatching { replaceSlots(en, values) }.getOrNull() ?: continue
        }
        return null
    }

    private fun compile(template: String): Regex {
        val parts = parse(template)
        val pattern = buildString {
            append('^')
            for (part in parts) {
                if (part.slot == null) append(Regex.escape(part.literal))
                else append("(.*?)")
            }
            append('$')
        }
        return Regex(pattern, setOf(RegexOption.DOT_MATCHES_ALL))
    }

    private fun replaceSlots(template: String, values: List<String>): String {
        val parts = parse(template)
        return buildString {
            for (part in parts) {
                if (part.slot == null) append(part.literal)
                else {
                    val value = values.getOrNull(part.slot).orEmpty()
                    append(I18nDictionary.translateValue(value))
                }
            }
        }
    }

    private fun parse(template: String): List<Part> {
        val result = mutableListOf<Part>()
        val regex = Regex("""\{\{(\d+)\}\}""")
        var cursor = 0
        var slotIndex = 0
        for (match in regex.findAll(template)) {
            if (match.range.first > cursor) result += Part(template.substring(cursor, match.range.first), null)
            result += Part("", slotIndex)
            slotIndex += 1
            cursor = match.range.last + 1
        }
        if (cursor < template.length) result += Part(template.substring(cursor), null)
        return result
    }
}
