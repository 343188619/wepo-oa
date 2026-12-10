package com.wepo.oa.data

object Verification {
    private val rootNames = setOf("理事会（常务理事会）", "常任理事会", "常务理事会")

    fun isCouncilSubtree(user: User?, departments: List<Department>): Boolean {
        if (user == null || user.role == "bot") return false
        if (user.verified != null) return user.verified == true
        return isInSubtree(user.deptId, departments)
    }

    fun isInSubtree(deptId: String?, departments: List<Department>): Boolean {
        if (deptId.isNullOrBlank()) return false
        val byId = departments.associateBy { it.id }
        val roots = departments.filter { it.name in rootNames }.map { it.id }.toSet()
        var current = byId[deptId]
        val visited = HashSet<String>()
        while (current != null && visited.add(current.id)) {
            if (current.id in roots) return true
            val parent = current.parentId ?: return false
            current = byId[parent]
        }
        return false
    }
}
