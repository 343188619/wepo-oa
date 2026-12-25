package org.wepo2021.office.designsystem.material

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.wepo2021.office.designsystem.theme.WeTheme

/** 群头像拼合所需的成员信息，避免 design-system 依赖业务数据模型。 */
data class WeGroupAvatarMember(
    val name: String,
    val avatarUrl: String? = null,
)

/**
 * 群头像：用群成员头像拼成 2x2 宫格（成员 ≥2 时），圆角方形 + 沙金细描边，与个人圆形头像形成区分；
 * 成员不足或无头像时回退为成员首字色块，只有 1 人及以下时显示群组图标。
 */
@Composable
fun WeGroupAvatar(
    name: String,
    members: List<WeGroupAvatarMember>,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
) {
    val colors = WeTheme.colors
    val density = LocalDensity.current
    val cellTargetPx = with(density) { (size / 2f).roundToPx() }.coerceIn(48, 256)
    val shape = RoundedCornerShape(size * 0.28f)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(colors.accentSoft)
            .border(1.dp, colors.sand.copy(alpha = 0.7f), shape),
        contentAlignment = Alignment.Center,
    ) {
        val cells = members.filter { it.name.isNotBlank() || !it.avatarUrl.isNullOrBlank() }.take(4)
        if (cells.size >= 2) {
            val rows = if (cells.size >= 3) {
                listOf(cells.take(2), cells.drop(2).take(2))
            } else {
                listOf(cells.take(2))
            }
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(1.5.dp),
                verticalArrangement = Arrangement.spacedBy(1.5.dp),
            ) {
                rows.forEach { rowMembers ->
                    Row(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(1.5.dp),
                    ) {
                        rowMembers.forEach { member ->
                            GroupAvatarCell(member, cellTargetPx, Modifier.weight(1f).fillMaxHeight())
                        }
                        if (rowMembers.size < 2) Spacer(Modifier.weight(1f))
                    }
                }
            }
        } else if (cells.size == 1 && !cells[0].avatarUrl.isNullOrBlank()) {
            Box(Modifier.fillMaxSize().padding(1.5.dp)) {
                WeAsyncImage(
                    url = cells[0].avatarUrl,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(size * 0.22f)),
                    targetWidthPx = cellTargetPx,
                    animatePlaceholder = false,
                )
            }
        } else {
            WeIcon(
                icon = WeIcons.People,
                contentDescription = null,
                size = size * 0.46f,
                tint = colors.ink2,
            )
        }
    }
}

@Composable
private fun GroupAvatarCell(member: WeGroupAvatarMember, targetWidthPx: Int, modifier: Modifier) {
    val colors = WeTheme.colors
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(colors.surface),
        contentAlignment = Alignment.Center,
    ) {
        if (!member.avatarUrl.isNullOrBlank()) {
            WeAsyncImage(
                url = member.avatarUrl,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                targetWidthPx = targetWidthPx,
                animatePlaceholder = false,
            )
        } else {
            WeText(
                text = member.name.trim().takeLast(1).ifBlank { "·" },
                style = WeTheme.type.caption2.copy(fontWeight = FontWeight.SemiBold),
                color = colors.ink2,
                maxLines = 1,
            )
        }
    }
}
