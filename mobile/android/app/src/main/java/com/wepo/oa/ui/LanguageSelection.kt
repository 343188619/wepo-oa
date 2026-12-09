package com.wepo.oa.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wepo.oa.R
import com.wepo.oa.data.AppState
import com.wepo.oa.ui.theme.Acid
import com.wepo.oa.ui.theme.Ink
import com.wepo.oa.ui.theme.Line
import com.wepo.oa.ui.theme.Muted
import com.wepo.oa.ui.theme.Panel
import com.wepo.oa.ui.theme.Paper
import com.wepo.oa.ui.theme.Paper2

@Composable
fun LanguageSelectionScreen(state: AppState) {
    var selected by remember { mutableStateOf(if (state.languageSelected) state.languageCode else "") }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Paper)
            .statusBarsPadding()
            .padding(horizontal = 24.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Image(
            painter = painterResource(R.drawable.ic_launcher_foreground),
            contentDescription = null,
            modifier = Modifier.size(64.dp)
        )
        Spacer(Modifier.height(22.dp))
        Text("选择语言", fontSize = 28.sp, fontWeight = FontWeight.Black, color = Ink)
        Text(
            "Choose your language",
            fontSize = 14.sp,
            color = Muted,
            localize = false,
            modifier = Modifier.padding(top = 6.dp)
        )
        Spacer(Modifier.height(30.dp))
        LanguageOption(
            title = "简体中文",
            subtitle = "Chinese (Simplified)",
            selected = selected == "zh",
            onClick = { selected = "zh" }
        )
        Spacer(Modifier.height(12.dp))
        LanguageOption(
            title = "English",
            subtitle = "英语",
            selected = selected == "en",
            onClick = { selected = "en" }
        )
        Spacer(Modifier.height(28.dp))
        PrimaryButton(
            text = "继续",
            enabled = selected.isNotBlank(),
            onClick = { state.selectLanguage(selected) }
        )
        Spacer(Modifier.height(14.dp))
        Text(
            if (selected == "en") "You can change the language later in Me → Settings → Experience."
            else "之后可在「我的 → 设置 → 体验」中切换语言。",
            fontSize = 11.sp,
            color = Muted,
            localize = false,
            modifier = Modifier.fillMaxWidth(),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
    }
}

@Composable
private fun LanguageOption(title: String, subtitle: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) Panel else Paper2)
            .border(if (selected) 2.dp else 1.dp, if (selected) Ink else Line, RoundedCornerShape(16.dp))
            .pressClickable { onClick() }
            .padding(horizontal = 18.dp, vertical = 18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Ink, localize = false)
            Text(subtitle, fontSize = 11.sp, color = Muted, localize = false)
        }
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(if (selected) Acid else Paper),
            contentAlignment = Alignment.Center
        ) {
            if (selected) Text("✓", fontSize = 13.sp, fontWeight = FontWeight.Black, color = Ink)
        }
    }
}
