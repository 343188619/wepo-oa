package com.wepo.oa.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.wepo.oa.R
import com.wepo.oa.data.AppState
import com.wepo.oa.data.User
import com.wepo.oa.ui.theme.Acid
import com.wepo.oa.ui.theme.Faint
import com.wepo.oa.ui.theme.Ink
import com.wepo.oa.ui.theme.Line
import com.wepo.oa.ui.theme.OnAccent
import com.wepo.oa.ui.theme.Muted
import com.wepo.oa.ui.theme.Panel
import com.wepo.oa.ui.theme.Paper
import com.wepo.oa.ui.theme.Paper2
import com.wepo.oa.util.initialsOf

val ToneColors = listOf(
    Color(0xFFDCEFE3),
    Color(0xFFF1E6C8),
    Color(0xFFE4E1F5),
    Color(0xFFF3DED6),
    Color(0xFFD9E8F2),
    Color(0xFFE8E8E1)
)

@Composable
fun Avatar(
    user: User? = null,
    name: String = user?.name ?: "",
    size: Dp = 42.dp,
    state: AppState? = null,
    showOnline: Boolean = false,
    imageUrl: String? = null
) {
    val tone = ToneColors[(user?.avatarTone ?: name.hashCode()).let { if (it < 0) -it else it } % ToneColors.size]
    val rawImage = imageUrl ?: com.wepo.oa.data.MediaCache.profileImage(
        user?.avatarUrl,
        user?.avatarVersion ?: user?.profileImageVersion
    )
    val url = rawImage?.let { state?.api?.fileUrl(it) }
    val context = LocalContext.current
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.32f))
            .background(tone)
            .border(1.dp, Ink.copy(alpha = 0.10f), RoundedCornerShape(size * 0.32f)),
        contentAlignment = Alignment.Center
    ) {
        if (!url.isNullOrBlank()) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(url)
                    .memoryCacheKey(com.wepo.oa.data.MediaCache.imageKey(url))
                    .diskCacheKey(com.wepo.oa.data.MediaCache.imageKey(url))
                    .crossfade(false)
                    .build(),
                contentDescription = name,
                modifier = Modifier.size(size).clip(RoundedCornerShape(size * 0.32f))
            )
        } else {
              Text(
                text = initialsOf(name),
                color = OnAccent,
                fontSize = (size.value * 0.34f).sp,
                fontWeight = FontWeight.Bold
            )
        }
        if (showOnline && user?.online == true) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(size * 0.26f)
                    .background(Acid)
                    .border(1.dp, Paper)
            )
        }
    }
}

@Composable
fun AppHeader(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    titleContent: (@Composable RowScope.() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    Column(modifier = Modifier.fillMaxWidth().background(Paper)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onBack != null) {
                Text(
                    text = "←",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = Ink,
                    modifier = Modifier
                        .pressClickableNoRipple(pressScale = 0.9f) { onBack() }
                        .size(44.dp)
                        .padding(end = 10.dp, top = 2.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                if (titleContent != null) {
                    Row(verticalAlignment = Alignment.CenterVertically, content = titleContent)
                } else {
                    Text(
                        text = title,
                        fontSize = if (onBack == null) 26.sp else 20.sp,
                        fontWeight = FontWeight.Black,
                        color = MaterialTheme.colorScheme.onBackground,
                        letterSpacing = (-0.4).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        fontSize = 11.sp,
                        color = Muted,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, content = actions)
        }
        Hairline()
    }
}

@Composable
fun Hairline(color: Color = Line) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(color)
    )
}

@Composable
fun SectionLabel(text: String, extra: String? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = Muted,
            letterSpacing = 1.5.sp,
            maxLines = 1,
            softWrap = false
        )
        if (!extra.isNullOrBlank()) {
            Text(
                text = extra,
                fontSize = 11.sp,
                lineHeight = 16.sp,
                color = Faint,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f).padding(start = 14.dp)
            )
        }
    }
}

@Composable
fun PrimaryButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 50.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (enabled) Ink else Paper2)
            .pressClickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (enabled) Paper else Faint,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.4.sp
        )
    }
}

@Composable
fun GhostButton(
    text: String,
    modifier: Modifier = Modifier,
    tone: Color = Ink,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(Panel)
            .border(1.dp, Line, RoundedCornerShape(13.dp))
            .pressClickable { onClick() }
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text = text, color = tone, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun Chip(text: String, selected: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit = {}) {
    val background by androidx.compose.animation.animateColorAsState(
        targetValue = if (selected) Acid else Color.Transparent,
        animationSpec = androidx.compose.animation.core.tween(180),
        label = "chipBackground"
    )
    val borderColor by androidx.compose.animation.animateColorAsState(
        targetValue = if (selected) Ink else Line,
        animationSpec = androidx.compose.animation.core.tween(180),
        label = "chipBorder"
    )
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(background)
            .border(1.dp, borderColor, RoundedCornerShape(12.dp))
            .pressClickable(pressScale = 0.94f) { onClick() }
            .heightIn(min = 40.dp)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Text(
            text = text,
            fontSize = 12.sp,
            color = if (selected) OnAccent else Ink,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
fun WField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String = "",
    singleLine: Boolean = true,
    minLines: Int = 1,
    keyboardType: KeyboardType = KeyboardType.Text,
    password: Boolean = false,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = label.uppercase(),
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = Muted,
            letterSpacing = 1.2.sp,
            modifier = Modifier.padding(bottom = 6.dp)
        )
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            placeholder = {
                if (placeholder.isNotBlank()) {
                    Text(placeholder, color = Faint, fontSize = 14.sp)
                }
            },
            singleLine = singleLine,
            minLines = minLines,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = Ink),
            visualTransformation = if (password) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Ink,
                unfocusedBorderColor = Line,
                focusedContainerColor = Panel,
                unfocusedContainerColor = Panel,
                cursorColor = Ink
            ),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
fun EmptyState(title: String, desc: String = "") {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 56.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Panel),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(R.drawable.ic_launcher_foreground),
                contentDescription = null,
                modifier = Modifier.size(34.dp)
            )
        }
        Spacer(Modifier.height(14.dp))
        Text(text = title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Ink)
        if (desc.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(text = desc, fontSize = 12.sp, color = Muted)
        }
    }
}

@Composable
fun LoadingView(text: String = "加载中") {
    val transition = rememberInfiniteTransition(label = "wepoLoading")
    val pulse by transition.animateFloat(
        initialValue = 0.82f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(tween(820), RepeatMode.Reverse),
        label = "wepoLoadingPulse"
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 56.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(
            painter = painterResource(R.drawable.ic_launcher_foreground),
            contentDescription = null,
            modifier = Modifier
                .size(46.dp)
                .graphicsLayer {
                    scaleX = pulse
                    scaleY = pulse
                    alpha = 0.72f + (pulse - 0.82f) * 0.9f
                }
        )
        Spacer(Modifier.height(12.dp))
        WepoSpinner(size = 22.dp, color = Ink, strokeWidth = 2.dp)
        Spacer(Modifier.height(10.dp))
        Text(text = text, fontSize = 12.sp, color = Muted, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun Badge(text: String, tone: Color = Acid, textColor: Color? = null) {
    val resolvedText = textColor ?: if (tone.luminance() > 0.55f) OnAccent else Ink
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(tone)
            .padding(horizontal = 7.dp, vertical = 3.dp)
    ) {
        Text(text = text, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = resolvedText)
    }
}

@Composable
fun MetaRow(left: String, right: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = left, fontSize = 11.sp, color = Muted, fontWeight = FontWeight.Medium)
        Text(text = right, fontSize = 11.sp, color = Faint, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun PanelBox(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(WepoRadius))
            .background(Panel)
            .border(1.dp, Line, RoundedCornerShape(WepoRadius))
            .animateContentSize()
            .padding(14.dp)
    ) {
        content()
    }
}

fun dpText(size: Int) = size.sp

@Composable
fun SmallAction(text: String, color: Color = Ink, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Text(
        text = text,
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        color = color,
        modifier = modifier
            .heightIn(min = 44.dp)
            .pressClickableNoRipple(pressScale = 0.92f) { onClick() }
            .padding(horizontal = 10.dp, vertical = 8.dp)
    )
}

@Composable
fun Dot() {
    Box(
        modifier = Modifier
            .size(6.dp)
            .clip(RoundedCornerShape(0.dp))
            .background(Acid)
    )
}

@Composable
fun SpacerW(width: Dp) = Spacer(Modifier.width(width))
