package com.wepo.oa.ui

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wepo.oa.data.AppState

/** 官方风格认证徽标：蓝色徽章 + 白色对勾，与社交平台认证标识一致。 */
private val VerifiedBlue = Color(0xFF1D9BF0)

@Composable
fun VerifiedBadge(state: AppState, userId: String?, modifier: Modifier = Modifier, size: Dp = 15.dp) {
    val user = state.userById(userId) ?: return
    if (!com.wepo.oa.data.Verification.isCouncilSubtree(user, state.boot?.departments.orEmpty())) return
    Icon(
        imageVector = Icons.Filled.Verified,
        contentDescription = t("理事会认证"),
        tint = VerifiedBlue,
        modifier = modifier.size(size)
    )
}
