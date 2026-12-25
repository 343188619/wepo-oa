package org.wepo2021.office.designsystem.material

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.wepo2021.office.designsystem.theme.WeTheme

/**
 * iOS 风格动效基座：全 App 统一使用同一组弹簧曲线，避免各页面各写一套时长与阻尼。
 * 参考 Apple Human Interface Guidelines：
 * - 可打断的弹簧动效为主（按压回弹、弹层、卡片出现）；
 * - 标准动画 0.25s~0.35s，不会拖沓；
 * - 「减少动态效果」开启时一律退化为瞬时/纯淡入淡出。
 */
object WeMotionSpecs {
    /** 按压反馈：响应快、回弹利落（类似 iOS 按钮 / 卡片按下）。 */
    fun <T> press(): SpringSpec<T> = spring(dampingRatio = 0.62f, stiffness = 900f)

    /** 小控件切换：开关拇指、复选勾、分段滑块落位。 */
    fun <T> snappy(): SpringSpec<T> = spring(dampingRatio = 0.78f, stiffness = 620f)

    /** 页面内元素出现 / 展开：柔和不回弹。 */
    fun <T> settle(): SpringSpec<T> = spring(dampingRatio = 0.86f, stiffness = 360f)

    /** 图标弹跳、徽章弹出：轻微过冲，增加灵动感。 */
    fun <T> bouncy(): SpringSpec<T> = spring(dampingRatio = 0.52f, stiffness = 520f)

    /** 底部弹层、对话框：更柔的阻尼，接近 iOS 系统弹层手感。 */
    fun <T> sheet(): SpringSpec<T> = spring(dampingRatio = 0.92f, stiffness = 400f)

    val fadeIn: TweenSpec<Float> = tween(durationMillis = 220, easing = FastOutSlowInEasing)
    val fadeOut: TweenSpec<Float> = tween(durationMillis = 180, easing = FastOutSlowInEasing)
}

/**
 * 全 App 统一的触感语义（对齐 iOS HIG 的几类核心触感，全部通过系统振动器按「触感用途」精细调幅）：
 * - [Tap]：轻点按钮 / 列表行（iOS light impact，短促、干脆）；
 * - [Selection]：分段控件、Tab、开关、滑块吸附（iOS selection tick）；
 * - [DoubleTick]：返回、新建群聊、通知、长按菜单弹出、好友申请发送等「连续微振两下」；
 * - [Heavy]：拉黑 / 删除等破坏性操作（iOS heavy impact，重振一下）；
 * - [Success]：登录 / 开启加速 / 发现新版本（iOS success，两下由轻到重上升）；
 * - [Warning]：失败 / 警告（iOS warning）；
 * - [LongPress]：长按拿起 / 拖动吸收；
 * - [None]：不震动（调用方已自带触感时用于避免重复）。
 */
enum class WeHaptic {
    None,
    Tap,
    Selection,
    DoubleTick,
    Heavy,
    Success,
    Warning,
    LongPress,
}

/**
 * 触感反馈引擎（iOS Haptics 手感）：
 * - Android 11+ 优先使用系统振动原语（PRIMITIVE_CLICK / TICK / LOW_TICK / THUD）组合出克制的短促触感，
 *   并以 [VibrationAttributes.USAGE_TOUCH] 投递，随系统「触感反馈」开关与强度设置走；
 * - 低版本或设备不支持原语时回退到 [HapticFeedbackConstants]（双段触感用 85ms 间隔补第二下）。
 * 系统关闭触感反馈时不震动。
 */
@Stable
class WeHaptics internal constructor(
    private val context: Context?,
    private val view: View?,
) {
    private val vibrator: Vibrator? by lazy(LazyThreadSafetyMode.NONE) {
        runCatching {
            val ctx = context ?: view?.context ?: return@runCatching null
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
        }.getOrNull()
    }
    private val mainHandler: Handler by lazy { Handler(Looper.getMainLooper()) }

    /** 选择变化：分段控件、Tab、开关、复选（对应 iOS selection tick）。 */
    fun selection() = play(WeHaptic.Selection)

    /** 轻触：图标按钮按下、轻量反馈（对应 iOS UIImpactFeedbackGenerator .light）。 */
    fun light() = play(WeHaptic.Tap)

    /** 普通点击（iOS light impact）。 */
    fun tap() = play(WeHaptic.Tap)

    /** 中等力度：拖拽拿起、吸附落位。 */
    fun medium() = play(WeHaptic.LongPress)

    fun longPress() = play(WeHaptic.LongPress)

    /** 操作成功（对应 iOS .success，两下上升触感）。 */
    fun success() = play(WeHaptic.Success)

    /** 操作失败 / 警告（对应 iOS .warning/.error）。 */
    fun warning() = play(WeHaptic.Warning)

    /** 连续微振两下（返回 / 新建群聊 / 通知 / 长按菜单 / 好友申请发送）。 */
    fun doubleTick() = play(WeHaptic.DoubleTick)

    /** 重振一下（拉黑 / 删除等破坏性操作）。 */
    fun heavy() = play(WeHaptic.Heavy)

    fun play(pattern: WeHaptic) {
        if (pattern == WeHaptic.None) return
        if (!hapticsEnabled()) return
        val vib = vibrator
        if (vib != null && vib.hasVibrator() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            playPrimitives(vib, pattern)
        ) {
            return
        }
        playLegacy(pattern)
    }

    private fun hapticsEnabled(): Boolean = runCatching {
        val ctx = context ?: view?.context ?: return@runCatching true
        val viewEnabled = view?.isHapticFeedbackEnabled != false
        viewEnabled && Settings.System.getInt(ctx.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) != 0
    }.getOrDefault(true)

    @RequiresApi(Build.VERSION_CODES.R)
    private fun playPrimitives(vib: Vibrator, pattern: WeHaptic): Boolean = runCatching {
        val click = VibrationEffect.Composition.PRIMITIVE_CLICK
        val tick = VibrationEffect.Composition.PRIMITIVE_TICK
        val lowTick = VibrationEffect.Composition.PRIMITIVE_LOW_TICK
        val thud = VibrationEffect.Composition.PRIMITIVE_THUD
        val needed: IntArray = when (pattern) {
            WeHaptic.Tap -> intArrayOf(click)
            WeHaptic.Selection -> intArrayOf(tick)
            WeHaptic.DoubleTick -> intArrayOf(click)
            WeHaptic.Heavy -> intArrayOf(thud)
            WeHaptic.Success -> intArrayOf(tick, click)
            WeHaptic.Warning -> intArrayOf(lowTick)
            WeHaptic.LongPress -> intArrayOf(lowTick, click)
            WeHaptic.None -> return true
        }
        if (!vib.areAllPrimitivesSupported(*needed)) return false
        val comp = VibrationEffect.startComposition()
        when (pattern) {
            WeHaptic.Tap -> comp.addPrimitive(click, 0.36f)
            WeHaptic.Selection -> comp.addPrimitive(tick, 0.60f)
            // 连续微振两下：间隔 85ms，幅度偏低，干净利落不拖沓
            WeHaptic.DoubleTick -> comp
                .addPrimitive(click, 0.40f)
                .addPrimitive(click, 0.40f, 85)
            WeHaptic.Heavy -> comp.addPrimitive(thud, 0.92f)
            // 成功：先轻后重两段上升触感（对应 iOS success）
            WeHaptic.Success -> comp
                .addPrimitive(tick, 0.45f)
                .addPrimitive(click, 0.70f, 90)
            WeHaptic.Warning -> comp
                .addPrimitive(lowTick, 0.72f)
                .addPrimitive(lowTick, 0.72f, 110)
            WeHaptic.LongPress -> comp
                .addPrimitive(lowTick, 0.48f)
                .addPrimitive(click, 0.55f, 22)
            WeHaptic.None -> return true
        }
        val effect = comp.compose()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            vib.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
        } else {
            vib.vibrate(effect)
        }
        true
    }.getOrDefault(false)

    private fun legacyConstant(pattern: WeHaptic): Int = when (pattern) {
        WeHaptic.Tap -> HapticFeedbackConstants.VIRTUAL_KEY
        WeHaptic.Selection -> HapticFeedbackConstants.CLOCK_TICK
        WeHaptic.DoubleTick -> HapticFeedbackConstants.CLOCK_TICK
        WeHaptic.Heavy -> HapticFeedbackConstants.LONG_PRESS
        WeHaptic.Success -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY
        WeHaptic.Warning -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS
        WeHaptic.LongPress -> HapticFeedbackConstants.LONG_PRESS
        WeHaptic.None -> HapticFeedbackConstants.VIRTUAL_KEY
    }

    private fun playLegacy(pattern: WeHaptic) {
        val v = view
        if (v != null) {
            runCatching { v.performHapticFeedback(legacyConstant(pattern)) }
            if (pattern == WeHaptic.DoubleTick || pattern == WeHaptic.Success || pattern == WeHaptic.Warning) {
                val gap = if (pattern == WeHaptic.Warning) 110L else 85L
                val constant = legacyConstant(pattern)
                mainHandler.postDelayed({ runCatching { v.performHapticFeedback(constant) } }, gap)
            }
            return
        }
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        runCatching {
            val ms = when (pattern) {
                WeHaptic.Heavy -> 28L
                WeHaptic.Warning -> 26L
                WeHaptic.LongPress -> 18L
                else -> 12L
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vib.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vib.vibrate(ms)
            }
        }
    }
}

@Composable
fun rememberWeHaptics(): WeHaptics {
    val view = LocalView.current
    val context = LocalContext.current
    return remember(view, context) { WeHaptics(context.applicationContext, view) }
}

/**
 * 列表 / 卡片错峰入场：淡入 + 轻微上浮，按 [index] 依次延迟（最多 8 档，避免长列表等待）。
 * 只执行一次；「减少动态效果」、调用方关闭（enabled=false，例如列表快速滑动时）或 durationMs<=0 时直接呈现。
 */
@Composable
fun Modifier.weAppear(
    index: Int = 0,
    riseDp: Float = 10f,
    enabled: Boolean = true,
    durationMs: Int = 300,
    delayStepMs: Int = 36,
): Modifier {
    val motion = WeTheme.motion
    val instant = motion.reduceMotion || !enabled || durationMs <= 0
    // 不需要入场动画时直接不加图形层，避免长列表每个条目常驻离屏层拖慢滚动
    if (instant) return this
    val density = LocalDensity.current
    val rise = with(density) { riseDp.dp.toPx() }
    val progress = remember { Animatable(0f) }
    var finished by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = durationMs,
                delayMillis = index.coerceIn(0, 8) * delayStepMs,
                easing = FastOutSlowInEasing,
            ),
        )
        // 动画结束后移除图形层，后续滚动不再为每个条目维护额外的离屏层
        finished = true
    }
    if (finished) return this
    return graphicsLayer {
        val p = progress.value
        alpha = p.coerceIn(0f, 1f)
        translationY = (1f - p) * rise
    }
}

/**
 * 随列表滚动速度自适应的入场动画：
 * - 列表静止/慢速滑动（首次进入）时保持完整的错峰淡入上浮；
 * - 快速滑动/惯性滚动时按速度线性削弱位移、时长与延迟，速度足够快时直接呈现，
 *   避免高速滑动过程中每个新进入视口的条目都启动图形层动画造成掉帧卡顿。
 */
@Composable
fun Modifier.weListAppear(
    listMotion: WeListMotion,
    index: Int = 0,
    riseDp: Float = 10f,
    enabled: Boolean = true,
): Modifier {
    // 已浏览过的页面再次进入（底部 Tab 来回切换）时直接呈现，避免整屏条目同时启动入场动画拖慢转场
    if (!enabled) return weAppear(enabled = false)
    val strength = listMotion.strength.coerceIn(0f, 1f)
    val fast = strength <= 0.04f
    return weAppear(
        index = index,
        riseDp = riseDp * strength,
        enabled = !fast,
        durationMs = (300f * (0.4f + 0.6f * strength)).toInt().coerceAtLeast(100),
        delayStepMs = (36f * strength).toInt(),
    )
}

/** iOS 风格加载指示器：圆环旋转；减少动态效果时静止显示。 */
@Composable
fun WeSpinner(
    modifier: Modifier = Modifier,
    size: Dp = 16.dp,
    color: Color = WeTheme.colors.headerInk,
    stroke: Dp = 2.dp,
) {
    val motion = WeTheme.motion
    val angle: Float = if (motion.reduceMotion) {
        0f
    } else {
        val transition = rememberInfiniteTransition(label = "weSpinner")
        val a: Float by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween<Float>(durationMillis = 900, easing = LinearEasing),
            ),
            label = "weSpinnerAngle",
        )
        a
    }
    Canvas(
        modifier
            .size(size)
            .graphicsLayer { rotationZ = angle },
    ) {
        val sw = stroke.toPx()
        val inset = sw / 2f
        drawArc(
            color = color.copy(alpha = 0.28f),
            startAngle = 0f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = Size(this.size.width - sw, this.size.height - sw),
            style = Stroke(width = sw, cap = StrokeCap.Round),
        )
        drawArc(
            color = color,
            startAngle = -90f,
            sweepAngle = 100f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = Size(this.size.width - sw, this.size.height - sw),
            style = Stroke(width = sw, cap = StrokeCap.Round),
        )
    }
}
