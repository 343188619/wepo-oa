package org.wepo2021.office.core.model

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import org.wepo2021.office.core.net.arr
import org.wepo2021.office.core.net.epochMillis
import org.wepo2021.office.core.net.str

/** GET /api/search 的分组结果。公文（documents）本期只做只读展示。 */
data class WeSearchResults(
    val contacts: List<WeUser> = emptyList(),
    val messages: List<WeMessage> = emptyList(),
    val documents: List<WeDocBrief> = emptyList(),
    val announcements: List<WeAnnouncement> = emptyList(),
    val files: List<WeDriveItem> = emptyList(),
    val approvals: List<WeApproval> = emptyList(),
) {
    val isEmpty: Boolean
        get() = contacts.isEmpty() && messages.isEmpty() && documents.isEmpty() &&
            announcements.isEmpty() && files.isEmpty() && approvals.isEmpty()

    companion object {
        fun parse(element: JsonElement, meId: String): WeSearchResults {
            val root = element as? JsonObject ?: return WeSearchResults()
            return WeSearchResults(
                contacts = root.arr("contacts").mapNotNull { (it as? JsonObject)?.let(WeUser::from) },
                messages = root.arr("messages").mapNotNull { item ->
                    val o = item as? JsonObject ?: return@mapNotNull null
                    WeMessage.from(o, o.str("conversationId").orEmpty())
                },
                documents = root.arr("documents").mapNotNull { item ->
                    val o = item as? JsonObject ?: return@mapNotNull null
                    WeDocBrief(
                        id = o.str("id").orEmpty(),
                        title = o.str("title").orEmpty(),
                        docNo = o.str("docNo").orEmpty(),
                        status = o.str("status").orEmpty(),
                        createdAt = o.epochMillis("createdAt") ?: 0L,
                    )
                },
                announcements = root.arr("announcements").mapNotNull { item ->
                    val o = item as? JsonObject ?: return@mapNotNull null
                    WeAnnouncement(
                        id = o.str("id").orEmpty(),
                        title = o.str("title").orEmpty(),
                        content = o.str("content").orEmpty(),
                        createdAt = o.epochMillis("createdAt") ?: 0L,
                    )
                },
                files = root.arr("files").mapNotNull { item ->
                    val o = item as? JsonObject ?: return@mapNotNull null
                    WeDriveItem(
                        id = o.str("id").orEmpty(),
                        name = o.str("name").orEmpty(),
                        isFolder = o.str("type") == "folder",
                        size = o.str("size")?.toLongOrNull() ?: 0L,
                        updatedAt = o.epochMillis("createdAt", "updatedAt") ?: 0L,
                        parentId = o.str("parentId"),
                    )
                },
                approvals = root.arr("approvals").mapNotNull { item ->
                    val o = item as? JsonObject ?: return@mapNotNull null
                    WeApproval(
                        id = o.str("id").orEmpty(),
                        title = o.str("title").orEmpty(),
                        status = o.str("status") ?: "pending",
                        revision = o.str("revision")?.toIntOrNull() ?: 0,
                        createdAt = o.epochMillis("createdAt") ?: 0L,
                    )
                },
            )
        }
    }
}

data class WeDocBrief(
    val id: String,
    val title: String,
    val docNo: String = "",
    val status: String = "",
    val createdAt: Long = 0L,
)

/** GET /api/me/sessions 的一行。 */
data class WeSession(
    val id: String,
    val deviceName: String,
    val platform: String,
    val appVersion: String,
    val lastSeen: Long,
    val current: Boolean,
)
