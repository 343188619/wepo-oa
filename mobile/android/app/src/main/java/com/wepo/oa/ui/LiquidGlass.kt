package com.wepo.oa.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * 底部导航的轻量玻璃材质。
 *
 * 早期版本会持续截取并转换后方内容层，在部分模拟器和 GPU 驱动上会阻塞主线程。
 * 这里改为纯绘制的半透明渐变与顶部高光，保留层次和对比度，不做高频位图回读。
 */
@Composable
fun LiquidGlassPanel(
    dark: Boolean,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(32.dp)
    Box(
        modifier = modifier
            .background(
                Brush.linearGradient(
                    if (dark) {
                        listOf(Color(0xD91B222B), Color(0xB311171D), Color(0xCC202832))
                    } else {
                        listOf(Color(0xF7FFFFFF), Color(0xDCEFF1EC), Color(0xF2FFFFFF))
                    }
                ),
                shape
            )
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            if (dark) Color(0x2EFFFFFF) else Color(0x66FFFFFF),
                            Color.Transparent
                        )
                    ),
                    shape
                )
        )
    }
}
