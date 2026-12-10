package com.wepo.oa.data

import org.junit.Assert.assertEquals
import org.junit.Test

class BusinessCountsTest {
    private val me = User(id = "me", role = "employee")

    @Test
    fun separatesMessageAndWorkbenchDomains() {
        val boot = Bootstrap(
            me = me,
            unreadCounts = mapOf("c1" to 3, "c2" to 2, "muted" to 1),
            notifications = listOf(
                Notification(id = "n1", read = false),
                Notification(id = "n2", read = false),
                Notification(id = "n3", read = true)
            ),
            friendRequests = listOf(
                FriendRequest(id = "f1", status = "pending", direction = "incoming"),
                FriendRequest(id = "f2", status = "pending", direction = "outgoing"),
                FriendRequest(id = "f3", status = "accepted", direction = "incoming")
            ),
            approvals = listOf(
                Approval(
                    id = "a1", applicantId = "other", status = "pending",
                    steps = listOf(ApprovalStep(approverId = "me", status = "current"))
                )
            ),
            documents = listOf(
                DocumentItem(
                    id = "d1", status = "审批中",
                    steps = listOf(DocumentStep(userId = "me", status = "waiting"))
                )
            ),
            todos = listOf(
                Todo(id = "t1", ownerId = "me", done = false),
                Todo(id = "t2", ownerId = "me", done = true),
                Todo(id = "t3", ownerId = "someone-else", done = false)
            ),
            announcements = listOf(
                Announcement(id = "an1", readBy = emptyList()),
                Announcement(id = "an2", readBy = listOf("me"))
            )
        )
        val counts = BusinessCounts.from(boot)
        assertEquals(6, counts.conversations)
        assertEquals(2, counts.notifications)
        assertEquals(8, counts.messages)
        assertEquals(1, counts.friendRequests)
        assertEquals(1, counts.approvals)
        assertEquals(1, counts.documents)
        assertEquals(1, counts.todos)
        assertEquals(1, counts.announcements)
        assertEquals(4, counts.workbench)
    }

    @Test
    fun excludesApplicantAndNonCurrentApprovers() {
        val mine = Approval(
            id = "own", applicantId = "me", status = "pending",
            steps = listOf(ApprovalStep(approverId = "me", status = "current"))
        )
        val future = Approval(
            id = "future", applicantId = "other", status = "pending",
            steps = listOf(
                ApprovalStep(approverId = "someone", status = "current"),
                ApprovalStep(approverId = "me", status = "pending")
            )
        )
        val other = Approval(
            id = "other", applicantId = "other", status = "pending",
            steps = listOf(ApprovalStep(approverId = "someone", status = "current"))
        )
        val boot = Bootstrap(me = me, approvals = listOf(mine, future, other))
        assertEquals(0, BusinessCounts.from(boot).approvals)
    }

    @Test
    fun privilegedMatchesExistingWorkbenchBehavior() {
        val approval = Approval(
            id = "a", applicantId = "other", status = "pending",
            steps = listOf(ApprovalStep(approverId = "someone", status = "current"))
        )
        val document = DocumentItem(
            id = "d", status = "审批中",
            steps = listOf(DocumentStep(userId = "someone", status = "current"))
        )
        val admin = me.copy(role = "admin")
        val counts = BusinessCounts.from(Bootstrap(me = admin, approvals = listOf(approval), documents = listOf(document)))
        assertEquals(1, counts.approvals)
        assertEquals(1, counts.documents)
    }

    @Test
    fun formatsLargeCountsWithoutLosingSemantics() {
        assertEquals("", BusinessCounts.badgeText(0))
        assertEquals("1", BusinessCounts.badgeText(1))
        assertEquals("99", BusinessCounts.badgeText(99))
        assertEquals("99+", BusinessCounts.badgeText(100))
        assertEquals("99+", BusinessCounts.badgeText(10000))
        assertEquals("3 未读消息", BusinessCounts.contentDescription(3, "未读消息"))
        assertEquals("99 个以上未读消息", BusinessCounts.contentDescription(100, "未读消息"))
    }
}
