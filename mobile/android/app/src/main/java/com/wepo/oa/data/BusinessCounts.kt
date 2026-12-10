package com.wepo.oa.data

/** 统一各导航与业务入口的待办口径，避免同一事项在不同页面出现不同数字。 */
object BusinessCounts {
    data class Values(
        val conversations: Int = 0,
        val notifications: Int = 0,
        val friendRequests: Int = 0,
        val approvals: Int = 0,
        val documents: Int = 0,
        val todos: Int = 0,
        val announcements: Int = 0
    ) {
        /** 消息导航只汇总聊天与系统通知；办公待办在另一个业务域单独提示。 */
        val messages: Int get() = conversations + notifications
        val workbench: Int get() = approvals + documents + todos + announcements
    }

    fun from(boot: Bootstrap?): Values {
        if (boot == null) return Values()
        val meId = boot.me.id
        val privileged = boot.me.role == "admin" || boot.me.role == "exec"
        return Values(
            conversations = boot.unreadCounts.values.sumOf { it.coerceAtLeast(0) },
            notifications = boot.notifications.count { !it.read },
            friendRequests = boot.friendRequests.count {
                it.status == "pending" && it.direction == "incoming"
            },
            approvals = boot.approvals.count { approval ->
                actionableApproval(approval, meId, privileged) && approval.applicantId != meId
            },
            documents = boot.documents.count { document ->
                actionableDocument(document, meId, privileged)
            },
            todos = boot.todos.count { !it.done && it.ownerId == meId },
            announcements = boot.announcements.count { !it.readBy.contains(meId) }
        )
    }

    fun actionableApproval(approval: Approval, meId: String, privileged: Boolean): Boolean {
        if (approval.status != "pending") return false
        // 与审批中心一致：只看当前第一个待处理节点，而不是所有历史/未来节点。
        val step = approval.steps.firstOrNull {
            it.status == "current" || it.status == "pending"
        } ?: return false
        return step.approverId == meId || privileged
    }

    fun actionableDocument(document: DocumentItem, meId: String, privileged: Boolean): Boolean {
        if (document.status in setOf("已归档", "已退回")) return false
        val step = document.steps.firstOrNull {
            it.status == "current" || it.status == "waiting"
        } ?: return false
        return step.userId == meId || privileged
    }

    fun badgeText(count: Int): String = when {
        count <= 0 -> ""
        count > 99 -> "99+"
        else -> count.toString()
    }

    fun contentDescription(count: Int, noun: String): String = when {
        count <= 0 -> "无$noun"
        count > 99 -> "99 个以上$noun"
        else -> "$count $noun"
    }
}
