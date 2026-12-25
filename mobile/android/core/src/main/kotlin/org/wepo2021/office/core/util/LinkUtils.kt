package org.wepo2021.office.core.util

import java.net.URI
import java.net.URL

/** 消息文本中的链接识别与规范化（支持无协议短链、主域名/子域名、带路径/参数/端口）。 */
object LinkUtils {
    private val URL_RE = Regex(
        """(?i)(?:(?:https?://)|(?:www\.))?[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?(?:\.[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)+(?::\d{2,5})?(?:[/?#][^\s，。；、！？）)】》"'<>]*)? """.trim(),
    )
    private val TRAILING = charArrayOf('.', ',', ';', ':', '!', '?', '，', '。', '；', '：', '！', '？', ')', '）', ']', '】', '》', '"')
    private val FILE_EXT = setOf(
        "pdf", "png", "jpg", "jpeg", "gif", "webp", "bmp", "svg", "ico", "mp3", "mp4", "mov", "avi", "mkv",
        "zip", "rar", "7z", "tar", "gz", "apk", "ipa", "exe", "dmg", "doc", "docx", "xls", "xlsx", "ppt",
        "pptx", "txt", "csv", "json", "xml", "html", "htm", "js", "css", "md",
    )
    private val COMMON_TLDS = setOf(
        "com", "cn", "org", "net", "io", "top", "cc", "me", "co", "info", "biz", "gov", "edu", "xyz", "app",
        "dev", "ai", "tv", "tech", "site", "online", "store", "vip", "pro", "club", "life", "news", "world",
        "global", "int", "mil", "hk", "tw", "mo", "jp", "kr", "sg", "uk", "us", "de", "fr", "ru", "in", "au",
        "ca", "ch", "eu", "nl", "se", "no", "fi", "dk", "es", "it", "br", "mx", "nz", "za", "ae", "sa", "th",
        "vn", "my", "ph", "id", "link", "live", "work", "team", "group", "cloud", "page", "wiki",
    )

    /** 取文本中第一个可识别的链接并规范化为 http(s) URL；没有则返回 null。 */
    fun extractFirstUrl(text: String): String? {
        for (match in URL_RE.findAll(text)) {
            val start = match.range.first
            if (start > 0 && text[start - 1] == '@') continue
            val end = match.range.last + 1
            if (end < text.length && (text[end].isLetterOrDigit() || text[end] == '@')) continue
            var candidate = match.value.trimEnd(*TRAILING)
            if (candidate.isBlank()) continue
            val normalized = normalize(candidate) ?: continue
            val host = hostOf(normalized)
            if (!likelyHost(host)) continue
            val tld = host.substringAfterLast('.', "").lowercase()
            if (tld in FILE_EXT) continue
            return normalized
        }
        return null
    }

    fun extractHost(text: String): String? = extractFirstUrl(text)?.let { hostOf(it) }

    /** 无协议补 https://；去掉首尾括号/标点；仅允许 http/https。 */
    fun normalize(input: String): String? {
        var raw = input.trim().trim('<', '>', '（', '(', '[', '【', '「')
            .trimEnd(*TRAILING)
        if (raw.isEmpty()) return null
        if (raw.startsWith("//")) {
            raw = "https:$raw"
        } else if (!Regex("^https?://", RegexOption.IGNORE_CASE).containsMatchIn(raw)) {
            if (Regex("^[a-z][a-z0-9+.-]*:", RegexOption.IGNORE_CASE).containsMatchIn(raw)) return null
            raw = "https://$raw"
        }
        return runCatching {
            val url = URL(raw)
            if (url.protocol != "http" && url.protocol != "https") return null
            val host = url.host?.lowercase()?.trimEnd('.') ?: return null
            if (host.isBlank() || (!host.contains('.') && !host.contains(':'))) return null
            url.toString()
        }.getOrNull()
    }

    fun hostOf(url: String): String = runCatching {
        URI(url).host?.lowercase()?.removePrefix("www.")?.trimEnd('.') ?: ""
    }.getOrDefault("")

    fun isOfficialHost(host: String): Boolean {
        val h = host.lowercase()
        return listOf("wepo2021.org", "wep2021.org", "danlanben.org", "kangchaokai.top", "qinglanshixing.com")
            .any { h == it || h.endsWith(".$it") } ||
            Regex("(^|\\.)(gov|edu|mil|int)(\\.[a-z]{2,})?$").containsMatchIn(h)
    }

    private fun likelyHost(host: String): Boolean {
        if (host.isBlank() || !host.contains('.')) return false
        val labels = host.split('.').filter { it.isNotBlank() }
        if (labels.size < 2) return false
        val tld = labels.last()
        if (tld.startsWith("xn--")) return true
        if (!Regex("^[a-z]{2,24}$").matches(tld)) return false
        if (tld.length == 2) return true
        return tld in COMMON_TLDS
    }
}
