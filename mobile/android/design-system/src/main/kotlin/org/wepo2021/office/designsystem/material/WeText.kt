package org.wepo2021.office.designsystem.material

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import org.wepo2021.office.designsystem.theme.WeTheme

/**
 * 统一文本入口：不接受 Material 的 LocalTextStyle，只走维科字阶。
 */
@Composable
fun WeText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = WeTheme.type.body,
    color: Color = WeTheme.colors.ink,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    textAlign: TextAlign? = null,
    softWrap: Boolean = true,
) {
    BasicText(
        text = text,
        modifier = modifier,
        style = style.copy(
            color = color,
            textAlign = textAlign ?: TextAlign.Unspecified,
        ),
        overflow = overflow,
        softWrap = softWrap,
        maxLines = maxLines,
    )
}
