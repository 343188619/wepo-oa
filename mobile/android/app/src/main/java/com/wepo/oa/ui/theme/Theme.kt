package com.wepo.oa.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

private val LightPaper = Color(0xFFF4F2ED)
private val LightPaper2 = Color(0xFFEAE7DF)
private val LightPanel = Color(0xFFFBFAF6)
private val LightInk = Color(0xFF0D0D0D)
private val LightMuted = Color(0x9E0D0D0D)
private val LightFaint = Color(0x700D0D0D)
private val LightLine = Color(0x2E0D0D0D)
private val LightDanger = Color(0xFFB83A2E)

private val DarkPaperColor = Color(0xFF0F1216)
private val DarkPaper2Color = Color(0xFF232A34)
private val DarkPanelColor = Color(0xFF171C24)
private val DarkInkColor = Color(0xFFF2F0EA)
private val DarkMutedColor = Color(0xC4F2F0EA)
private val DarkFaintColor = Color(0x93F2F0EA)
private val DarkLineColor = Color(0x42F2F0EA)
private val DarkDangerColor = Color(0xFFFF8A80)

// 既有界面大量直接引用语义色。使用全局 Compose 状态可让这些页面在主题切换时同步重组，
// 无需逐个替换为 MaterialTheme.colorScheme。
var Paper by mutableStateOf(LightPaper)
var Paper2 by mutableStateOf(LightPaper2)
var Panel by mutableStateOf(LightPanel)
var Ink by mutableStateOf(LightInk)
var Acid by mutableStateOf(Color(0xFF7DF7A3))
var Muted by mutableStateOf(LightMuted)
var Faint by mutableStateOf(LightFaint)
var Line by mutableStateOf(LightLine)
var Danger by mutableStateOf(LightDanger)
var OnAccent by mutableStateOf(Color(0xFF101418))
var TransferSurface by mutableStateOf(Color(0xFF0D0D0D))
var TransferOnSurface by mutableStateOf(Color(0xFFF4F2ED))
var isDarkTheme by mutableStateOf(false)
var DarkPaper = DarkPaperColor

private val LightColors = lightColorScheme(
    primary = LightInk,
    onPrimary = LightPaper,
    secondary = Color(0xFF7DF7A3),
    onSecondary = LightInk,
    background = LightPaper,
    onBackground = LightInk,
    surface = LightPanel,
    onSurface = LightInk,
    surfaceVariant = LightPaper2,
    onSurfaceVariant = LightMuted,
    outline = LightLine,
    error = LightDanger
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFF2F0EA),
    onPrimary = Color(0xFF0D0D0D),
    secondary = Color(0xFF8CFFB2),
    onSecondary = Color(0xFF0D0D0D),
    background = DarkPaperColor,
    onBackground = DarkInkColor,
    surface = DarkPanelColor,
    onSurface = DarkInkColor,
    surfaceVariant = DarkPaper2Color,
    onSurfaceVariant = DarkMutedColor,
    outline = DarkLineColor,
    error = DarkDangerColor
)

private val WepoTypography = Typography(
    displayLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Black, fontSize = 40.sp, letterSpacing = (-1.2).sp),
    headlineLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Black, fontSize = 30.sp, letterSpacing = (-0.8).sp),
    headlineMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 24.sp),
    titleLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 19.sp),
    titleMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
    bodyLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 22.sp),
    bodySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 13.sp),
    labelSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 10.sp, letterSpacing = 1.sp)
)

@Composable
fun WepoTheme(
    themeMode: String = "system",
    darkTheme: Boolean = when (themeMode) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    },
    content: @Composable () -> Unit
) {
    Paper = if (darkTheme) DarkPaperColor else LightPaper
    Paper2 = if (darkTheme) DarkPaper2Color else LightPaper2
    Panel = if (darkTheme) DarkPanelColor else LightPanel
    Ink = if (darkTheme) DarkInkColor else LightInk
    Muted = if (darkTheme) DarkMutedColor else LightMuted
    Faint = if (darkTheme) DarkFaintColor else LightFaint
    Line = if (darkTheme) DarkLineColor else LightLine
    Danger = if (darkTheme) DarkDangerColor else LightDanger
    isDarkTheme = darkTheme
    Acid = if (darkTheme) Color(0xFF8CFFB2) else Color(0xFF7DF7A3)
    OnAccent = Color(0xFF101418)
    TransferSurface = if (darkTheme) Paper2 else Color(0xFF0D0D0D)
    TransferOnSurface = if (darkTheme) Ink else LightPaper

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
            WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = !darkTheme
            window.statusBarColor = android.graphics.Color.TRANSPARENT
            window.navigationBarColor = android.graphics.Color.TRANSPARENT
        }
    }
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = WepoTypography,
        content = content
    )
}
