package org.wepo2021.office.feature.auth

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.wepo2021.office.designsystem.R
import org.wepo2021.office.designsystem.i18n.LocalStrings
import org.wepo2021.office.designsystem.material.WeText
import org.wepo2021.office.designsystem.theme.WeTheme

/** 毛泽东寄语（按句分行展示，文字保持原文）。 */
private val SPLASH_QUOTE_LINES = listOf(
    "世界是你们的，也是我们的，",
    "但是归根结底是你们的。",
    "你们青年人朝气蓬勃，正在兴旺时期，",
    "好像早晨八九点钟的太阳。",
)
private const val SPLASH_QUOTE_CLIMAX = "希望寄托在你们身上。"
private const val SPLASH_QUOTE_AUTHOR = "——毛泽东"

/**
 * 启动画面：深祖母绿品牌底色 + 朝阳暖光与同心光环 + 官方徽记，
 * 随后逐句浮现寄语，整体淡入节奏克制、有层次，最后自动进入应用。
 */
@Composable
fun SplashScreen(onDone: () -> Unit, modifier: Modifier = Modifier) {
    val strings = LocalStrings.current
    val reduceMotion = WeTheme.motion.reduceMotion
    var entered by remember { mutableStateOf(false) }
    val totalMs = if (reduceMotion) 2200L else 3600L
    LaunchedEffect(Unit) {
        entered = true
        delay(totalMs)
        onDone()
    }

    // 品牌色（与桌面图标、冷启动窗口底色保持同一套深祖母绿 + 砂金）
    val bgTop = Color(0xFF264438)
    val bgMid = Color(0xFF1B3128)
    val bgBottom = Color(0xFF101E18)
    val sand = Color(0xFFE9C57C)
    val sandSoft = Color(0xFFF3DDAE)
    val ivory = Color(0xFFF7F2E7)

    val glow by animateFloatAsState(
        targetValue = if (entered) 1f else 0.25f,
        animationSpec = tween(durationMillis = if (reduceMotion) 500 else 1700, easing = LinearOutSlowInEasing),
        label = "splashGlow",
    )
    val brandAlpha by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(durationMillis = if (reduceMotion) 260 else 720, easing = FastOutSlowInEasing),
        label = "splashBrandAlpha",
    )
    val brandScale by animateFloatAsState(
        targetValue = if (entered) 1f else 0.86f,
        animationSpec = tween(durationMillis = if (reduceMotion) 300 else 820, easing = FastOutSlowInEasing),
        label = "splashBrandScale",
    )
    val haloAlpha by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(durationMillis = if (reduceMotion) 300 else 900, delayMillis = if (reduceMotion) 0 else 120),
        label = "splashHalo",
    )
    val ruleWidth by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(durationMillis = if (reduceMotion) 300 else 780, delayMillis = if (reduceMotion) 100 else 520, easing = FastOutSlowInEasing),
        label = "splashRule",
    )

    val transition = rememberInfiniteTransition(label = "splashInfinity")
    val ripple by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(3400, easing = LinearEasing)),
        label = "splashRipple",
    )
    val shimmer by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1500, easing = LinearEasing)),
        label = "splashShimmer",
    )
    val haloSpin by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(36000, easing = LinearEasing)),
        label = "splashHaloSpin",
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bgMid),
    ) {
        // 背景：朝阳暖光、扩散光环、边角装饰弧线
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Brush.verticalGradient(listOf(bgTop, bgMid, bgBottom)))
            val cx = size.width / 2f
            val cy = size.height * 0.30f

            // 早晨八九点钟的太阳：柔和暖光
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFFFE2A6).copy(alpha = 0.30f * glow),
                        sand.copy(alpha = 0.13f * glow),
                        Color.Transparent,
                    ),
                    center = Offset(cx, cy),
                    radius = size.width * 0.86f,
                ),
                radius = size.width * 0.86f,
                center = Offset(cx, cy),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFFFE9BC).copy(alpha = 0.22f * glow),
                        Color.Transparent,
                    ),
                    center = Offset(cx, cy),
                    radius = size.width * 0.34f,
                ),
                radius = size.width * 0.34f,
                center = Offset(cx, cy),
            )

            // 自徽记向外扩散的晨光涟漪（减少动态时改为静态细环）
            val baseR = 74.dp.toPx()
            if (reduceMotion) {
                drawCircle(
                    color = sand.copy(alpha = 0.09f * haloAlpha),
                    radius = baseR,
                    center = Offset(cx, cy),
                    style = Stroke(width = 1.dp.toPx()),
                )
                drawCircle(
                    color = sand.copy(alpha = 0.05f * haloAlpha),
                    radius = baseR + 24.dp.toPx(),
                    center = Offset(cx, cy),
                    style = Stroke(width = 1.dp.toPx()),
                )
            } else {
                for (k in 0 until 3) {
                    val p = ((ripple + k / 3f) % 1f + 1f) % 1f
                    val radius = baseR + p * 82.dp.toPx()
                    val a = (1f - p) * 0.17f * glow
                    drawCircle(
                        color = sand.copy(alpha = a),
                        radius = radius,
                        center = Offset(cx, cy),
                        style = Stroke(width = 1.1.dp.toPx()),
                    )
                }
            }

            // 边角装饰弧线，呼应应用内的纹样语言
            val arcColor = sand.copy(alpha = 0.055f * glow)
            drawCircle(
                color = arcColor,
                radius = size.width * 0.58f,
                center = Offset(-size.width * 0.10f, size.height * 0.96f),
                style = Stroke(width = 1.2.dp.toPx()),
            )
            drawCircle(
                color = arcColor.copy(alpha = 0.04f * glow),
                radius = size.width * 0.72f,
                center = Offset(-size.width * 0.10f, size.height * 0.96f),
                style = Stroke(width = 1.2.dp.toPx()),
            )
            drawCircle(
                color = arcColor,
                radius = size.width * 0.46f,
                center = Offset(size.width * 1.08f, size.height * 0.06f),
                style = Stroke(width = 1.2.dp.toPx()),
            )
            drawCircle(
                color = arcColor.copy(alpha = 0.04f * glow),
                radius = size.width * 0.62f,
                center = Offset(size.width * 1.08f, size.height * 0.06f),
                style = Stroke(width = 1.2.dp.toPx()),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 30.dp)
                .padding(top = 8.dp, bottom = 56.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            // 徽记与外圈砂金印章环
            Box(
                modifier = Modifier.size(136.dp),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = haloAlpha
                            rotationZ = if (reduceMotion) 0f else haloSpin
                        },
                ) {
                    val c = Offset(size.width / 2f, size.height / 2f)
                    val ringR = size.minDimension * 0.455f
                    drawCircle(
                        brush = Brush.sweepGradient(
                            listOf(
                                sand.copy(alpha = 0.10f),
                                sandSoft.copy(alpha = 0.85f),
                                sand.copy(alpha = 0.28f),
                                sandSoft.copy(alpha = 0.80f),
                                sand.copy(alpha = 0.10f),
                            ),
                            center = c,
                        ),
                        radius = ringR,
                        center = c,
                        style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round),
                    )
                    drawCircle(
                        color = sand.copy(alpha = 0.22f),
                        radius = ringR - 7.dp.toPx(),
                        center = c,
                        style = Stroke(width = 0.8.dp.toPx()),
                    )
                    for (i in 0 until 4) {
                        val angle = Math.toRadians((i * 90 + 45).toDouble())
                        drawCircle(
                            color = sandSoft.copy(alpha = 0.92f),
                            radius = 2.1.dp.toPx(),
                            center = Offset(
                                c.x + (ringR * kotlin.math.cos(angle)).toFloat(),
                                c.y + (ringR * kotlin.math.sin(angle)).toFloat(),
                            ),
                        )
                    }
                }
                Image(
                    painter = painterResource(R.drawable.wepo_logo),
                    contentDescription = null,
                    modifier = Modifier
                        .size(86.dp)
                        .graphicsLayer {
                            // 首帧即保证品牌可见，避免冷启动切换时闪出纯背景空屏
                            alpha = 0.55f + 0.45f * brandAlpha
                            scaleX = brandScale
                            scaleY = brandScale
                        },
                )
            }
            Spacer(Modifier.height(16.dp))
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.graphicsLayer {
                    alpha = 0.55f + 0.45f * brandAlpha
                    val s = 0.96f + 0.04f * brandScale
                    scaleX = s
                    scaleY = s
                },
            ) {
                WeText(
                    text = strings.appName,
                    style = WeTheme.type.title2.copy(letterSpacing = 3.sp),
                    color = ivory,
                )
                Spacer(Modifier.height(6.dp))
                WeText(
                    text = strings.appLatin,
                    style = WeTheme.type.caption1.copy(letterSpacing = 5.sp),
                    color = sandSoft.copy(alpha = 0.70f),
                )
            }

            Spacer(Modifier.height(20.dp))
            // 细金分隔线：由中点向两侧展开
            Box(
                modifier = Modifier
                    .width(72.dp * ruleWidth.coerceIn(0f, 1f))
                    .height(1.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.horizontalGradient(
                            listOf(Color.Transparent, sand.copy(alpha = 0.72f), Color.Transparent),
                        ),
                    ),
            )
            Spacer(Modifier.height(24.dp))

            // 寄语：逐句上浮淡入
            Column(
                modifier = Modifier.widthIn(max = 348.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val baseDelay = if (reduceMotion) 200L else 640L
                val stepDelay = if (reduceMotion) 0L else 155L
                val lineDuration = if (reduceMotion) 280 else 560
                SPLASH_QUOTE_LINES.forEachIndexed { index, line ->
                    val lineAlpha by animateFloatAsState(
                        targetValue = if (entered) 1f else 0f,
                        animationSpec = tween(
                            durationMillis = lineDuration,
                            delayMillis = (baseDelay + index * stepDelay).toInt(),
                            easing = FastOutSlowInEasing,
                        ),
                        label = "splashLine$index",
                    )
                    WeText(
                        text = line,
                        style = WeTheme.type.body.copy(
                            fontSize = 15.5.sp,
                            lineHeight = 28.sp,
                            letterSpacing = 0.6.sp,
                        ),
                        color = ivory.copy(alpha = 0.92f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                alpha = lineAlpha
                                translationY = (1f - lineAlpha) * 10.dp.toPx()
                            },
                    )
                }
                Spacer(Modifier.height(6.dp))
                val climaxAlpha by animateFloatAsState(
                    targetValue = if (entered) 1f else 0f,
                    animationSpec = tween(
                        durationMillis = if (reduceMotion) 300 else 680,
                        delayMillis = (baseDelay + SPLASH_QUOTE_LINES.size * stepDelay + 40).toInt(),
                        easing = FastOutSlowInEasing,
                    ),
                    label = "splashClimax",
                )
                WeText(
                    text = SPLASH_QUOTE_CLIMAX,
                    style = WeTheme.type.title3.copy(
                        fontSize = 18.sp,
                        lineHeight = 30.sp,
                        letterSpacing = 1.2.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = sandSoft,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            alpha = climaxAlpha
                            translationY = (1f - climaxAlpha) * 12.dp.toPx()
                        },
                )
                Spacer(Modifier.height(8.dp))
                val authorAlpha by animateFloatAsState(
                    targetValue = if (entered) 1f else 0f,
                    animationSpec = tween(
                        durationMillis = if (reduceMotion) 280 else 560,
                        delayMillis = (baseDelay + (SPLASH_QUOTE_LINES.size + 1) * stepDelay + 180).toInt(),
                        easing = FastOutSlowInEasing,
                    ),
                    label = "splashAuthor",
                )
                WeText(
                    text = SPLASH_QUOTE_AUTHOR,
                    style = WeTheme.type.subhead.copy(letterSpacing = 0.8.sp),
                    color = sand.copy(alpha = 0.86f),
                    textAlign = TextAlign.End,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 6.dp)
                        .graphicsLayer { alpha = authorAlpha },
                )
            }

            Spacer(Modifier.height(30.dp))
            val taglineAlpha by animateFloatAsState(
                targetValue = if (entered) 1f else 0f,
                animationSpec = tween(
                    durationMillis = if (reduceMotion) 280 else 620,
                    delayMillis = if (reduceMotion) 400 else 1500,
                ),
                label = "splashTagline",
            )
            WeText(
                text = strings.tagline,
                style = WeTheme.type.caption1.copy(letterSpacing = 0.4.sp),
                color = ivory.copy(alpha = 0.42f),
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .graphicsLayer { alpha = taglineAlpha },
            )
            Spacer(Modifier.height(6.dp))
            WeText(
                text = "维科生态协会 · wepo2021.org",
                style = WeTheme.type.caption2.copy(letterSpacing = 0.3.sp),
                color = ivory.copy(alpha = 0.30f),
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .graphicsLayer { alpha = taglineAlpha },
            )
        }

        // 底部流光加载线
        val loadingAlpha by animateFloatAsState(
            targetValue = if (entered) 1f else 0f,
            animationSpec = tween(
                durationMillis = if (reduceMotion) 300 else 520,
                delayMillis = if (reduceMotion) 100 else 820,
            ),
            label = "splashLoading",
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 34.dp)
                .width(96.dp)
                .height(3.dp)
                .clip(CircleShape)
                .background(sand.copy(alpha = 0.14f * loadingAlpha)),
        ) {
            if (reduceMotion) {
                Box(
                    Modifier
                        .align(Alignment.Center)
                        .width(30.dp)
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(sand.copy(alpha = 0.75f * loadingAlpha)),
                )
            } else {
                Box(
                    Modifier
                        .align(Alignment.CenterStart)
                        .graphicsLayer {
                            alpha = loadingAlpha
                            translationX = (shimmer * 70.dp.toPx())
                        }
                        .width(26.dp)
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.horizontalGradient(
                                listOf(Color.Transparent, sand, sandSoft, Color.Transparent),
                            ),
                        ),
                )
            }
        }
    }
}
