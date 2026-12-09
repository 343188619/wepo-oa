package com.wepo.oa.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.wepo.oa.ui.theme.Acid
import com.wepo.oa.ui.theme.Danger
import com.wepo.oa.ui.theme.Ink
import com.wepo.oa.ui.theme.Line
import com.wepo.oa.ui.theme.Muted
import com.wepo.oa.ui.theme.Panel
import com.wepo.oa.ui.theme.Paper
import com.wepo.oa.ui.theme.Paper2

/** iOS 风格连续圆角的近似：大半径 + 轻微描边 + 柔和层次。 */
val WepoRadiusSmall = 12.dp
val WepoRadius = 20.dp
val WepoRadiusLarge = 28.dp

fun Modifier.wepoCard(
    radius: Dp = WepoRadius,
    color: Color = Panel,
    border: Color = Line
): Modifier = this
    .clip(RoundedCornerShape(radius))
    .background(color)
    .border(1.dp, border, RoundedCornerShape(radius))

@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmText: String = "确认",
    cancelText: String = "取消",
    danger: Boolean = false,
    busy: Boolean = false,
    content: (@Composable () -> Unit)? = null,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = { if (!busy) onDismiss() }) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .wepoCard(radius = WepoRadiusLarge)
                .verticalScroll(rememberScrollState())
                .padding(24.dp)
        ) {
            Text(title, fontSize = 20.sp, fontWeight = FontWeight.Black, color = Ink, letterSpacing = (-0.4).sp)
            Spacer(Modifier.height(10.dp))
            Text(message, fontSize = 13.sp, lineHeight = 21.sp, color = Muted)
            if (content != null) {
                Spacer(Modifier.height(14.dp))
                content()
            }
            Spacer(Modifier.height(22.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TextButton(
                    onClick = onDismiss,
                    enabled = !busy,
                    modifier = Modifier.weight(1f).height(46.dp)
                ) {
                    Text(cancelText, color = Muted, fontWeight = FontWeight.Bold)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (danger) Danger else Ink)
                        .pressClickable(enabled = !busy) { onConfirm() },
                    contentAlignment = Alignment.Center
                ) {
                    if (busy) {
                        CircularProgressIndicator(color = Paper, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                    } else {
                        Text(confirmText, color = Paper, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun WepoSwitch(checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true) {
    Box(
        modifier = Modifier
            .width(48.dp)
            .height(28.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (checked) Acid else Paper2)
            .border(1.dp, if (checked) Ink.copy(alpha = 0.18f) else Line, RoundedCornerShape(14.dp))
            .pressClickable(enabled = enabled, pressScale = 0.96f) { onChange(!checked) },
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .padding(3.dp)
                .size(22.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(if (checked) Ink else Panel)
        )
    }
}

@Composable
fun InlineLoading(text: String = "正在加载…", modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth().padding(24.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        CircularProgressIndicator(color = Ink, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, fontSize = 12.sp, color = Muted)
    }
}

@Composable
fun InlineError(message: String, onRetry: (() -> Unit)? = null) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(message, fontSize = 12.sp, color = Danger, lineHeight = 19.sp)
        if (onRetry != null) {
            Spacer(Modifier.height(10.dp))
            GhostButton("重新加载", onClick = onRetry)
        }
    }
}

@Composable
fun UndoSnackbar(
    visible: Boolean,
    message: String,
    actionText: String = "撤销",
    onUndo: () -> Unit,
    onDismiss: () -> Unit
) {
    AnimatedVisibility(visible = visible, enter = fadeIn(), exit = fadeOut()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 10.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Ink)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(message, color = Paper, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Text(
                actionText,
                color = Acid,
                fontSize = 12.sp,
                fontWeight = FontWeight.Black,
                modifier = Modifier.pressClickableNoRipple {
                    onUndo()
                    onDismiss()
                }.padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    }
}
