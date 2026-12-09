package com.wepo.oa.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wepo.oa.R
import com.wepo.oa.data.AppState
import com.wepo.oa.ui.theme.Ink
import com.wepo.oa.ui.theme.Line
import com.wepo.oa.ui.theme.Muted
import com.wepo.oa.ui.theme.Paper

enum class WindowClass { Compact, Medium, Expanded }

@Composable
fun rememberWindowClass(): WindowClass {
    val widthDp = with(LocalDensity.current) {
        androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp
    }
    return when {
        widthDp >= 840.dp -> WindowClass.Expanded
        widthDp >= 600.dp -> WindowClass.Medium
        else -> WindowClass.Compact
    }
}

@Composable
fun AdaptiveMasterDetail(
    state: AppState,
    master: @Composable (Modifier) -> Unit,
    detail: @Composable (Modifier) -> Unit,
    showDetail: Boolean,
    modifier: Modifier = Modifier
) {
    val window = rememberWindowClass()
    if (window == WindowClass.Expanded) {
        val configuration = LocalConfiguration.current
        val masterWidth = if (configuration.screenWidthDp >= 1200) 420.dp else 356.dp
        Row(modifier = modifier.fillMaxSize().background(Paper)) {
            master(Modifier.width(masterWidth).fillMaxHeight())
            Box(Modifier.width(1.dp).fillMaxHeight().background(Line))
            Box(Modifier.weight(1f).fillMaxHeight()) {
                if (showDetail) detail(Modifier.fillMaxSize()) else detail(Modifier.fillMaxSize())
            }
        }
    } else {
        Box(modifier = modifier.fillMaxSize()) {
            if (!showDetail) master(Modifier.fillMaxSize()) else detail(Modifier.fillMaxSize())
        }
    }
}

@Composable
fun AdaptiveContent(
    content: @Composable (Modifier) -> Unit
) {
    val window = rememberWindowClass()
    val maxWidth = when (window) {
        WindowClass.Compact -> Dp.Unspecified
        WindowClass.Medium -> 720.dp
        WindowClass.Expanded -> 1280.dp
    }
    Box(modifier = Modifier.fillMaxSize().background(Paper), contentAlignment = Alignment.TopCenter) {
        content(
            Modifier
                .then(if (maxWidth == Dp.Unspecified) Modifier else Modifier.widthIn(max = maxWidth))
                .fillMaxSize()
        )
    }
}

@Composable
fun EmptyDetailPlaceholder(title: String = "选择一项查看详情", subtitle: String = "在左侧列表中选择内容") {
    Box(Modifier.fillMaxSize().background(Paper), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Image(
                painter = painterResource(R.drawable.ic_launcher_foreground),
                contentDescription = null,
                modifier = Modifier.size(58.dp)
            )
            Spacer(Modifier.height(12.dp))
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Ink)
            Text(subtitle, fontSize = 11.sp, color = Muted)
        }
    }
}
