package com.wepo.oa.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wepo.oa.ui.theme.Ink
import com.wepo.oa.ui.theme.Muted
import com.wepo.oa.ui.theme.Panel
import com.wepo.oa.ui.theme.Paper
import com.wepo.oa.ui.theme.Paper2

private val commonEmojis = listOf(
    "😀", "😁", "😂", "🤣", "😊", "😍", "😘", "😎", "🤔", "😅",
    "😭", "😢", "😡", "😱", "🥳", "🤝", "👍", "👏", "🙏", "💪",
    "👌", "✌️", "❤️", "💔", "🔥", "🎉", "🎊", "✨", "⭐", "☀️",
    "🌙", "☕", "🍵", "🚀", "💡", "📌", "📎", "✅", "❌", "⚠️"
)

@Composable
fun EmojiPanel(onEmoji: (String) -> Unit, onBackspace: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(176.dp)
            .background(Paper2)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text("常用表情", fontSize = 10.sp, color = Muted, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
            columns = androidx.compose.foundation.lazy.grid.GridCells.Fixed(8),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.weight(1f)
        ) {
            items(commonEmojis.size) { index ->
                Box(
                    modifier = Modifier
                        .height(34.dp)
                        .clickable { onEmoji(commonEmojis[index]) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(commonEmojis[index], fontSize = 22.sp)
                }
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Text("删除", fontSize = 12.sp, color = Ink, modifier = Modifier.clickable { onBackspace() }.padding(8.dp))
        }
    }
}

@Composable
fun FullscreenMessageEditor(
    text: String,
    selection: androidx.compose.ui.text.TextRange,
    sending: Boolean,
    onDismiss: () -> Unit,
    onValueChange: (TextFieldValue) -> Unit,
    onSend: () -> Unit
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Paper)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("取消", color = Muted, fontSize = 13.sp, modifier = Modifier.clickable { onDismiss() }.padding(6.dp))
            Spacer(Modifier.weight(1f))
            Text("全屏输入", color = Ink, fontSize = 15.sp, fontWeight = FontWeight.Black)
            Spacer(Modifier.weight(1f))
            Text(
                if (sending) "发送中" else "发送",
                color = if (sending || text.isBlank()) Muted else Ink,
                fontSize = 13.sp,
                fontWeight = FontWeight.Black,
                modifier = Modifier.clickable(enabled = !sending && text.isNotBlank()) { onSend() }.padding(6.dp)
            )
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 8.dp)
                .background(Panel)
                .padding(16.dp)
        ) {
            if (text.isEmpty()) Text("输入消息，支持多行编辑…", color = Muted, fontSize = 16.sp)
            BasicTextField(
                value = TextFieldValue(text, selection),
                onValueChange = onValueChange,
                textStyle = TextStyle(color = Ink, fontSize = 17.sp, lineHeight = 27.sp),
                cursorBrush = SolidColor(Ink),
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .focusRequester(focusRequester)
            )
        }
        Text(
            "${text.length} 字 · 切换不会丢失草稿",
            fontSize = 10.sp,
            color = Muted,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
        )
    }
}
