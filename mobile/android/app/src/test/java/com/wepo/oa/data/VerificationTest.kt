package com.wepo.oa.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VerificationTest {
    private val departments = listOf(
        Department("d1", "理事会（常务理事会）"),
        Department("d2", "主席（理事长）", parentId = "d1"),
        Department("d3", "副主席", parentId = "d2"),
        Department("other", "项目管理部", parentId = "d1"),
        Department("outside", "科学顾问委员会", parentId = null),
        Department("cycle-a", "异常环 A", parentId = "cycle-b"),
        Department("cycle-b", "异常环 B", parentId = "cycle-a")
    )

    @Test
    fun verifiesWholeCouncilTreeAndExcludesUnrelatedDepartment() {
        assertTrue(Verification.isInSubtree("d1", departments))
        assertTrue(Verification.isInSubtree("d2", departments))
        assertTrue(Verification.isInSubtree("d3", departments))
        assertTrue(Verification.isInSubtree("other", departments))
        assertFalse(Verification.isInSubtree("outside", departments))
        assertFalse(Verification.isInSubtree("missing", departments))
        assertFalse(Verification.isInSubtree("cycle-a", departments))
    }

    @Test
    fun serverFieldWinsAndBotsAreNeverVerified() {
        val user = User(id = "u", deptId = "outside", verified = true)
        assertTrue(Verification.isCouncilSubtree(user, departments))
        assertFalse(Verification.isCouncilSubtree(user.copy(role = "bot"), departments))
        assertFalse(Verification.isCouncilSubtree(user.copy(verified = null), departments))
    }
}
