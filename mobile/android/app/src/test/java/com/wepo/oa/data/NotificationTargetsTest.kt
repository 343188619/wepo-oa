package com.wepo.oa.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NotificationTargetsTest {
    @Test
    fun parsesConversationAndNotificationLinks() {
        val chat = NotificationTargets.parse("chat:c4c9a9937")
        assertEquals("c4c9a9937", chat.conversationId)

        val web = NotificationTargets.parse("/chat/c-abc_123?from=notification")
        assertEquals("c-abc_123", web.conversationId)

        val notification = NotificationTargets.parse("notifications:a04c1157-a740-41f7-979c-97a2c284a103")
        assertEquals("a04c1157-a740-41f7-979c-97a2c284a103", notification.notificationId)

        val explicit = NotificationTargets.parse("approvals", explicitNotificationId = "n1", explicitConversationId = "c2")
        assertEquals("n1", explicit.notificationId)
        assertEquals("c2", explicit.conversationId)
    }

    @Test
    fun rejectsPathTraversalAndArbitraryApiIds() {
        assertNull(NotificationTargets.parse("chat:../../admin").conversationId)
        assertNull(NotificationTargets.parse("notifications/..%2F..%2Fusers").notificationId)
        assertNull(NotificationTargets.cleanId("a".repeat(129)))
        assertEquals("safe-id_1", NotificationTargets.cleanId("safe-id_1"))
    }
}
