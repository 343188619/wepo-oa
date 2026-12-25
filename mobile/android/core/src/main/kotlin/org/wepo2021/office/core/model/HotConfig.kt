package org.wepo2021.office.core.model

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.wepo2021.office.core.net.bool
import org.wepo2021.office.core.net.obj
import org.wepo2021.office.core.net.str

/**
 * 全局热更新配置（远程运营配置）：开屏、强制/可选弹窗、强制横幅、节假日装饰、聊天背景、悬浮挂件、动态入口、功能开关与文案。
 * 全部内容支持图片 URL、内联 HTML、远程 HTML 页面；带生效时间、版本、角色/用户/部门定向与展示频控。
 */
data class HotTarget(
    val enabled: Boolean = true,
    val startAt: Long? = null,
    val endAt: Long? = null,
    val minVersionCode: Int = 0,
    val maxVersionCode: Int = 0,
    val roles: List<String> = emptyList(),
    val userIds: List<String> = emptyList(),
    val depts: List<String> = emptyList(),
    val platforms: List<String> = emptyList(),
) {
    fun matches(user: WeUser?, versionCode: Int, platform: String, now: Long): Boolean {
        if (!enabled) return false
        if (startAt != null && now < startAt) return false
        if (endAt != null && now > endAt) return false
        if (minVersionCode > 0 && versionCode < minVersionCode) return false
        if (maxVersionCode > 0 && versionCode > maxVersionCode) return false
        if (platforms.isNotEmpty() && platforms.none { it.equals(platform, true) }) return false
        if (roles.isNotEmpty() && (user == null || roles.none { it.equals(user.role, true) })) return false
        if (userIds.isNotEmpty() && (user == null || user.id !in userIds)) return false
        if (depts.isNotEmpty() && (user == null || user.deptId == null || user.deptId !in depts)) return false
        return true
    }
}

data class HotSplash(
    val id: String = "",
    val title: String = "",
    val render: String = "image",
    val imageUrl: String? = null,
    val html: String? = null,
    val htmlUrl: String? = null,
    val link: String? = null,
    val backgroundColor: String? = null,
    val durationSeconds: Int = 5,
    val skipAfterSeconds: Int = 1,
    val skipDisabled: Boolean = false,
    val frequency: String = "launch",
    val target: HotTarget = HotTarget(),
)

data class HotPopup(
    val id: String = "",
    val title: String = "",
    val render: String = "html",
    val imageUrl: String? = null,
    val html: String? = null,
    val htmlUrl: String? = null,
    val link: String? = null,
    val buttonText: String? = null,
    val closeText: String? = null,
    val dismissible: Boolean = true,
    val closeDelaySeconds: Int = 0,
    val showDelayMs: Int = 500,
    /** 弹窗内容区高度（dp）；0 表示按渲染类型使用默认高度（HTML 300 / 图片 340）。 */
    val contentHeightDp: Int = 0,
    val frequency: String = "once",
    val priority: Int = 0,
    val target: HotTarget = HotTarget(),
)

data class HotBanner(
    val id: String = "",
    val text: String = "",
    val iconUrl: String? = null,
    val imageUrl: String? = null,
    val bgColor: String? = null,
    val textColor: String? = null,
    val link: String? = null,
    val dismissible: Boolean = true,
    val marquee: Boolean = false,
    val priority: Int = 0,
    val frequency: String = "always",
    /** native=原生横幅内容；html=横幅内容区域用 HTML 渲染（容器、关闭按钮仍为原生）。 */
    val render: String = "native",
    val html: String? = null,
    val htmlUrl: String? = null,
    /** top=全局顶部横幅；chat=聊天界面内横幅。 */
    val placement: String = "top",
    val heightDp: Int = 56,
    val target: HotTarget = HotTarget(),
)

data class HotFestival(
    val id: String = "",
    val name: String = "",
    val backgroundImageUrl: String? = null,
    val backgroundOpacity: Float = 0.35f,
    val headerDecoUrl: String? = null,
    /** 页头挂饰 HTML（仅挂饰区域用 HTML 渲染，页头其余部分保持原生）。 */
    val headerDecoHtml: String? = null,
    val badgeText: String? = null,
    /** 页头角标 HTML（仅角标区域用 HTML 渲染）。 */
    val badgeHtml: String? = null,
    val accentColor: String? = null,
    val chatBackgroundUrl: String? = null,
    val target: HotTarget = HotTarget(),
)

data class HotChatBackground(
    val enabled: Boolean = false,
    val url: String? = null,
    val dim: Float = 0.12f,
    val conversations: Map<String, String> = emptyMap(),
    /** 聊天背景 HTML（仅聊天背景区域用 HTML 渲染）。 */
    val html: String? = null,
    val htmlUrl: String? = null,
    val perConversationHtml: Map<String, String> = emptyMap(),
)

data class HotFloating(
    val id: String = "",
    val title: String = "",
    val imageUrl: String? = null,
    val text: String? = null,
    val bgColor: String? = null,
    val link: String? = null,
    val side: String = "right",
    val bottomOffsetDp: Int = 180,
    val dismissible: Boolean = true,
    val frequency: String = "launch",
    /** native=原生挂件；html=挂件内容区域用 HTML 渲染（关闭按钮与拖拽仍为原生）。 */
    val render: String = "native",
    val html: String? = null,
    val htmlUrl: String? = null,
    val sizeDp: Int = 62,
    val target: HotTarget = HotTarget(),
)

data class HotEntry(
    val id: String = "",
    val title: String = "",
    val iconUrl: String? = null,
    val icon: String? = null,
    val bgColor: String? = null,
    val link: String? = null,
    val priority: Int = 0,
    /** 图标位置用 HTML 渲染（原生胶囊容器与文字保持不变）。 */
    val iconHtml: String? = null,
    val target: HotTarget = HotTarget(),
)

data class HotConfig(
    val enabled: Boolean = false,
    val version: Long = 0L,
    val updatedAt: String? = null,
    val splash: HotSplash? = null,
    val popups: List<HotPopup> = emptyList(),
    val banners: List<HotBanner> = emptyList(),
    val festival: HotFestival? = null,
    val chatBackground: HotChatBackground? = null,
    val floating: List<HotFloating> = emptyList(),
    val entries: List<HotEntry> = emptyList(),
    val flags: Map<String, Boolean> = emptyMap(),
    val texts: Map<String, String> = emptyMap(),
) {
    fun flag(name: String, fallback: Boolean = false): Boolean = flags[name] ?: fallback

    fun text(name: String, fallback: String = ""): String = texts[name]?.takeIf { it.isNotBlank() } ?: fallback

    /** 按当前用户、版本、时间过滤定向条件；无效/过期/未启用的条目不参与展示。 */
    fun filteredFor(
        user: WeUser?,
        versionCode: Int,
        now: Long = System.currentTimeMillis(),
        platform: String = "android",
    ): HotConfig {
        if (!enabled) return HotConfig()
        fun ok(t: HotTarget) = t.matches(user, versionCode, platform, now)
        return copy(
            splash = splash?.takeIf { ok(it.target) },
            popups = popups.filter { ok(it.target) }.sortedByDescending { it.priority },
            banners = banners.filter { ok(it.target) }.sortedByDescending { it.priority },
            festival = festival?.takeIf { ok(it.target) },
            chatBackground = chatBackground?.takeIf {
                it.enabled && (
                    !it.url.isNullOrBlank() || !it.html.isNullOrBlank() || !it.htmlUrl.isNullOrBlank() ||
                        it.conversations.isNotEmpty() || it.perConversationHtml.isNotEmpty()
                    )
            },
            floating = floating.filter { ok(it.target) },
            entries = entries.filter { ok(it.target) }.sortedBy { it.priority },
        )
    }

    companion object {
        fun parse(root: JsonObject): HotConfig {
            val raw = root.obj("config") ?: root
            val enabled = raw.bool("enabled") ?: true
            val version = raw.str("version")?.toLongOrNull() ?: 0L
            val flags = raw.obj("flags")?.mapValues { it.value.let { v -> (v as? JsonPrimitive)?.content == "true" } } ?: emptyMap()
            val texts = raw.obj("texts")?.mapValues { (it.value as? JsonPrimitive)?.content.orEmpty() } ?: emptyMap()
            return HotConfig(
                enabled = enabled,
                version = version,
                updatedAt = raw.str("updatedAt"),
                splash = raw.obj("splash")?.takeIf { (it.bool("enabled") ?: true) }?.let { parseSplash(it) },
                popups = (raw["popups"] as? JsonArray)?.mapNotNull { (it as? JsonObject)?.let(::parsePopup) } ?: emptyList(),
                banners = (raw["banners"] as? JsonArray)?.mapNotNull { (it as? JsonObject)?.let(::parseBanner) } ?: emptyList(),
                festival = raw.obj("festival")?.takeIf { (it.bool("enabled") ?: true) }?.let { parseFestival(it) },
                chatBackground = raw.obj("chatBackground")?.let { parseChatBackground(it) },
                floating = (raw["floating"] as? JsonArray)?.mapNotNull { (it as? JsonObject)?.let(::parseFloating) } ?: emptyList(),
                entries = (raw["entries"] as? JsonArray)?.mapNotNull { (it as? JsonObject)?.let(::parseEntry) } ?: emptyList(),
                flags = flags,
                texts = texts,
            )
        }

        private fun parseTarget(o: JsonObject): HotTarget = HotTarget(
            enabled = o.bool("enabled") ?: true,
            startAt = parseTime(o.str("startAt")),
            endAt = parseTime(o.str("endAt")),
            minVersionCode = o.str("minVersionCode")?.toIntOrNull() ?: 0,
            maxVersionCode = o.str("maxVersionCode")?.toIntOrNull() ?: 0,
            roles = stringList(o, "roles"),
            userIds = stringList(o, "userIds"),
            depts = stringList(o, "depts"),
            platforms = stringList(o, "platforms"),
        )

        private fun parseSplash(o: JsonObject): HotSplash = HotSplash(
            id = o.str("id").orEmpty(),
            title = o.str("title").orEmpty(),
            render = o.str("render")?.lowercase() ?: if (!o.str("html").isNullOrBlank() || !o.str("htmlUrl").isNullOrBlank()) "html" else "image",
            imageUrl = o.str("imageUrl"),
            html = o.str("html"),
            htmlUrl = o.str("htmlUrl"),
            link = o.str("link"),
            backgroundColor = o.str("backgroundColor"),
            durationSeconds = (o.str("durationSeconds")?.toIntOrNull() ?: 5).coerceIn(1, 30),
            skipAfterSeconds = (o.str("skipAfterSeconds")?.toIntOrNull() ?: 1).coerceIn(0, 30),
            skipDisabled = o.bool("skipDisabled") ?: false,
            frequency = o.str("frequency") ?: "launch",
            target = parseTarget(o),
        )

        private fun parsePopup(o: JsonObject): HotPopup = HotPopup(
            id = o.str("id").orEmpty(),
            title = o.str("title").orEmpty(),
            render = o.str("render")?.lowercase() ?: if (!o.str("imageUrl").isNullOrBlank()) "image" else "html",
            imageUrl = o.str("imageUrl"),
            html = o.str("html"),
            htmlUrl = o.str("htmlUrl"),
            link = o.str("link"),
            buttonText = o.str("buttonText"),
            closeText = o.str("closeText"),
            dismissible = o.bool("dismissible") ?: true,
            closeDelaySeconds = (o.str("closeDelaySeconds")?.toIntOrNull() ?: 0).coerceIn(0, 60),
            showDelayMs = (o.str("showDelayMs")?.toIntOrNull() ?: 500).coerceIn(0, 30_000),
            contentHeightDp = (o.str("contentHeightDp")?.toIntOrNull() ?: 0).coerceIn(0, 640),
            frequency = o.str("frequency") ?: "once",
            priority = o.str("priority")?.toIntOrNull() ?: 0,
            target = parseTarget(o),
        )

        private fun parseBanner(o: JsonObject): HotBanner = HotBanner(
            id = o.str("id").orEmpty(),
            text = o.str("text").orEmpty(),
            iconUrl = o.str("iconUrl"),
            imageUrl = o.str("imageUrl"),
            bgColor = o.str("bgColor"),
            textColor = o.str("textColor"),
            link = o.str("link"),
            dismissible = o.bool("dismissible") ?: true,
            marquee = o.bool("marquee") ?: false,
            priority = o.str("priority")?.toIntOrNull() ?: 0,
            frequency = o.str("frequency") ?: "always",
            render = o.str("render")?.lowercase() ?: if (!o.str("html").isNullOrBlank() || !o.str("htmlUrl").isNullOrBlank()) "html" else "native",
            html = o.str("html"),
            htmlUrl = o.str("htmlUrl"),
            placement = if (o.str("placement")?.lowercase() == "chat") "chat" else "top",
            heightDp = (o.str("heightDp")?.toIntOrNull() ?: 56).coerceIn(36, 140),
            target = parseTarget(o),
        )

        private fun parseFestival(o: JsonObject): HotFestival = HotFestival(
            id = o.str("id").orEmpty(),
            name = o.str("name").orEmpty(),
            backgroundImageUrl = o.str("backgroundImageUrl"),
            backgroundOpacity = (o.str("backgroundOpacity")?.toFloatOrNull() ?: 0.35f).coerceIn(0f, 1f),
            headerDecoUrl = o.str("headerDecoUrl"),
            headerDecoHtml = o.str("headerDecoHtml"),
            badgeText = o.str("badgeText"),
            badgeHtml = o.str("badgeHtml"),
            accentColor = o.str("accentColor"),
            chatBackgroundUrl = o.str("chatBackgroundUrl"),
            target = parseTarget(o),
        )

        private fun parseChatBackground(o: JsonObject): HotChatBackground {
            val convMap = o.obj("conversations")?.mapNotNull { (k, v) ->
                val url = (v as? JsonPrimitive)?.content
                if (url.isNullOrBlank()) null else k to url
            }?.toMap() ?: emptyMap()
            val convHtml = o.obj("conversationsHtml")?.mapNotNull { (k, v) ->
                val html = (v as? JsonPrimitive)?.content
                if (html.isNullOrBlank()) null else k to html
            }?.toMap() ?: emptyMap()
            return HotChatBackground(
                enabled = o.bool("enabled") ?: true,
                url = o.str("url"),
                dim = (o.str("dim")?.toFloatOrNull() ?: 0.12f).coerceIn(0f, 0.9f),
                conversations = convMap,
                html = o.str("html"),
                htmlUrl = o.str("htmlUrl"),
                perConversationHtml = convHtml,
            )
        }

        private fun parseFloating(o: JsonObject): HotFloating = HotFloating(
            id = o.str("id").orEmpty(),
            title = o.str("title").orEmpty(),
            imageUrl = o.str("imageUrl"),
            text = o.str("text"),
            bgColor = o.str("bgColor"),
            link = o.str("link"),
            side = if (o.str("side") == "left") "left" else "right",
            bottomOffsetDp = (o.str("bottomOffsetDp")?.toIntOrNull() ?: 112).coerceIn(88, 480),
            dismissible = o.bool("dismissible") ?: true,
            frequency = o.str("frequency") ?: "launch",
            render = o.str("render")?.lowercase() ?: if (!o.str("html").isNullOrBlank() || !o.str("htmlUrl").isNullOrBlank()) "html" else "native",
            html = o.str("html"),
            htmlUrl = o.str("htmlUrl"),
            sizeDp = (o.str("sizeDp")?.toIntOrNull() ?: 62).coerceIn(40, 120),
            target = parseTarget(o),
        )

        private fun parseEntry(o: JsonObject): HotEntry = HotEntry(
            id = o.str("id").orEmpty(),
            title = o.str("title").orEmpty(),
            iconUrl = o.str("iconUrl"),
            icon = o.str("icon"),
            bgColor = o.str("bgColor"),
            link = o.str("link"),
            priority = o.str("priority")?.toIntOrNull() ?: 0,
            iconHtml = o.str("iconHtml"),
            target = parseTarget(o),
        )

        private fun stringList(o: JsonObject, key: String): List<String> =
            (o[key] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content?.takeIf { s -> s.isNotBlank() } } ?: emptyList()

        private fun parseTime(value: String?): Long? {
            val raw = value?.trim().orEmpty()
            if (raw.isEmpty()) return null
            raw.toLongOrNull()?.let { return if (it in 1..9_999_999_999L) it * 1000L else it }
            return runCatching { java.time.Instant.parse(raw).toEpochMilli() }.getOrNull()
                ?: runCatching { java.time.OffsetDateTime.parse(raw).toInstant().toEpochMilli() }.getOrNull()
                ?: runCatching {
                    java.time.LocalDateTime.parse(raw.replace(' ', 'T'))
                        .atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
                }.getOrNull()
        }
    }
}
