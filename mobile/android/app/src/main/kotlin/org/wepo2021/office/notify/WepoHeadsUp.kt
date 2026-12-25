package org.wepo2021.office.notify

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import org.wepo2021.office.MainActivity
import org.wepo2021.office.designsystem.R as DsR

/**
 * 应用外消息悬浮横幅：在其他应用/桌面/锁屏之上展示新消息、业务通知与来电（类似 iOS 顶部横幅）。
 * 需要「显示在其他应用上层」权限；未授权时静默跳过，由系统通知横幅（高优先级渠道）兜底。
 * 自动 8 秒消失，可点击横幅直达会话/通知，也可点 × 关闭；重复到达时替换为最新一条。
 */
object WepoHeadsUp {

    private const val AUTO_DISMISS_MS = 8_000L
    private val mainHandler = Handler(Looper.getMainLooper())
    private var currentView: View? = null
    private var appContext: Context? = null
    private val dismissRunnable = Runnable { dismissInternal() }

    fun showMessage(context: Context, title: String, body: String, link: String?) {
        show(context, title.ifBlank { "新消息" }, body, link, alert = { WepoMessageAlert.message(it) })
    }

    fun showNotice(context: Context, title: String, body: String, link: String?) {
        show(context, title.ifBlank { "新通知" }, body, link, alert = { WepoMessageAlert.notice(it) })
    }

    fun showCall(context: Context, title: String, body: String) {
        show(context, title, body, null)
    }

    private var pulseAnimator: android.animation.ObjectAnimator? = null
    private var pulseAnimatorY: android.animation.ObjectAnimator? = null

    private fun canShowOverlay(app: Context): Boolean {
        if (!Settings.canDrawOverlays(app)) return false
        val lifecycle = androidx.lifecycle.ProcessLifecycleOwner.get().lifecycle
        return !lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
    }

    private fun dpF(context: Context, value: Float): Float =
        value * context.resources.displayMetrics.density

    private fun cardWidthPx(context: Context, ratio: Float = 0.86f, maxDp: Int = 520): Int {
        val dm = context.resources.displayMetrics
        return minOf((dm.widthPixels * ratio).toInt(), dp(context, maxDp))
    }

    private fun rounded(
        context: Context,
        fill: Int,
        radiusDp: Int,
        strokeDp: Int = 0,
        strokeColor: Int = 0,
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dpF(context, radiusDp.toFloat())
        setColor(fill)
        if (strokeDp > 0) setStroke(dp(context, strokeDp).coerceAtLeast(1), strokeColor)
    }

    private fun gradientRounded(
        context: Context,
        colors: IntArray,
        radiusDp: Int,
        strokeDp: Int = 0,
        strokeColor: Int = 0,
    ): GradientDrawable = GradientDrawable(GradientDrawable.Orientation.TL_BR, colors).apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dpF(context, radiusDp.toFloat())
        if (strokeDp > 0) setStroke(dp(context, strokeDp).coerceAtLeast(1), strokeColor)
    }

    private fun label(context: Context, text: String, sizeSp: Float, color: Int, bold: Boolean = false): TextView =
        TextView(context).apply {
            this.text = text
            textSize = sizeSp
            setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
            includeFontPadding = false
        }

    /**
     * 后台收到 DING：全屏遮罩 + 居中大尺寸酒红鎏金紧急卡片（悬浮窗权限已授权且在后台时展示）。
     * 锁屏/禁止悬浮窗时由高优先级通知 + 全屏 Intent（DingActivity）兜底，确保一定看得见。
     */
    fun showDingLarge(
        context: Context,
        title: String,
        body: String,
        senderName: String,
        deptName: String,
        senderTitle: String,
        link: String?,
    ) {
        val app = context.applicationContext
        if (!canShowOverlay(app)) return
        mainHandler.post {
            if (!canShowOverlay(app)) return@post
            dismissInternal(immediate = true)
            val wm = app.getSystemService(WindowManager::class.java) ?: return@post
            val gold = Color.parseColor("#E8C27A")
            val goldInk = Color.parseColor("#3A1A12")
            val ivory = Color.parseColor("#FAF3E6")
            val muted = Color.parseColor("#D9BE8A")
            val root = FrameLayout(app).apply {
                setBackgroundColor(Color.parseColor("#CC120507"))
                layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
            }
            val card = LinearLayout(app).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(app, 22), dp(app, 20), dp(app, 22), dp(app, 20))
                background = gradientRounded(
                    app,
                    intArrayOf(Color.parseColor("#3D141B"), Color.parseColor("#200B10")),
                    radiusDp = 26,
                    strokeDp = 2,
                    strokeColor = gold,
                )
                elevation = dp(app, 24).toFloat()
                layoutParams = FrameLayout.LayoutParams(cardWidthPx(app), FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
            }
            // 顶部：响铃徽章 + 标题 + 紧急标签
            val head = LinearLayout(app).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val badge = label(app, "🔔", 20f, goldInk).apply {
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    gradientType = GradientDrawable.RADIAL_GRADIENT
                    colors = intArrayOf(Color.parseColor("#FFE9BE"), gold)
                    gradientRadius = dpF(app, 22f)
                }
                layoutParams = LinearLayout.LayoutParams(dp(app, 42), dp(app, 42))
            }
            head.addView(badge)
            val headTexts = LinearLayout(app).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(app, 10) }
            }
            headTexts.addView(label(app, "DING 强提醒", 19f, ivory, bold = true))
            headTexts.addView(label(app, "紧急消息 · 请立即处理", 12f, gold).apply {
                setPadding(0, dp(app, 3), 0, 0)
            })
            head.addView(headTexts)
            head.addView(label(app, "紧急", 11f, Color.WHITE, bold = true).apply {
                gravity = Gravity.CENTER
                background = rounded(app, Color.parseColor("#C2363F"), 20)
                setPadding(dp(app, 9), dp(app, 3), dp(app, 9), dp(app, 3))
            })
            card.addView(head)
            // 发件人：维科生态协会 · 部门 · 职务 · 姓名
            val meta = listOf(
                "维科生态协会",
                deptName.trim().takeIf { it.isNotEmpty() },
                senderTitle.trim().takeIf { it.isNotEmpty() },
                senderName.trim().takeIf { it.isNotEmpty() },
            ).filterNotNull().joinToString(" · ")
            if (meta.isNotBlank()) {
                card.addView(label(app, meta, 12f, muted).apply {
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setPadding(0, dp(app, 12), 0, 0)
                })
            }
            val divider = View(app).apply {
                setBackgroundColor(Color.argb(72, 232, 194, 122))
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(app, 1).coerceAtLeast(1)).apply {
                    topMargin = dp(app, 10)
                    bottomMargin = dp(app, 10)
                }
            }
            card.addView(divider)
            val cleanBody = body.trim().ifBlank { if (title.isNotBlank()) title else "请尽快查看会话" }
            card.addView(label(app, cleanBody, 16f, ivory).apply {
                maxLines = 6
                ellipsize = TextUtils.TruncateAt.END
                setLineSpacing(dpF(app, 4f), 1f)
            })
            card.addView(label(app, "正在语音播报两遍 · 闹钟音量已调至最大", 11f, muted).apply {
                setPadding(0, dp(app, 12), 0, 0)
            })
            // 操作按钮：稍后处理 / 立即查看
            val actions = LinearLayout(app).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = dp(app, 18)
                }
            }
            val later = label(app, "稍后处理", 15f, gold, bold = true).apply {
                gravity = Gravity.CENTER
                background = rounded(app, Color.parseColor("#14FFFFFF"), 14, 1, Color.argb(150, 232, 194, 122))
                layoutParams = LinearLayout.LayoutParams(0, dp(app, 48), 1f).apply { rightMargin = dp(app, 6) }
                setOnClickListener {
                    mainHandler.removeCallbacks(dismissRunnable)
                    dismissInternal(true)
                }
            }
            val view = label(app, "立即查看", 15f, goldInk, bold = true).apply {
                gravity = Gravity.CENTER
                background = rounded(app, gold, 14)
                layoutParams = LinearLayout.LayoutParams(0, dp(app, 48), 1f).apply { leftMargin = dp(app, 6) }
                setOnClickListener {
                    mainHandler.removeCallbacks(dismissRunnable)
                    // 先借可见悬浮窗拉起界面，再关闭悬浮卡片（否则 Android 10+ 会拦截后台启动 Activity）
                    openApp(app, link)
                    dismissInternal()
                }
            }
            actions.addView(later)
            actions.addView(view)
            card.addView(actions)
            root.addView(card)
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT,
            )
            val added = runCatching { wm.addView(root, params); true }.getOrDefault(false)
            if (!added) return@post
            appContext = app
            currentView = root
            // DING 悬浮卡片：强振动提醒（语音播报由 DingAlertPlayer 以闹钟通道负责）
            runCatching { WepoMessageAlert.ding(app) }
            root.alpha = 0f
            root.animate().alpha(1f).setDuration(220L).start()
            // 轻微呼吸缩放，突出「紧急」分量
            runCatching {
                pulseAnimator = android.animation.ObjectAnimator.ofFloat(card, "scaleX", 1f, 1.016f, 1f).apply {
                    duration = 1600L
                    repeatCount = android.animation.ValueAnimator.INFINITE
                    start()
                }
                pulseAnimatorY = android.animation.ObjectAnimator.ofFloat(card, "scaleY", 1f, 1.016f, 1f).apply {
                    duration = 1600L
                    repeatCount = android.animation.ValueAnimator.INFINITE
                    start()
                }
            }
            mainHandler.removeCallbacks(dismissRunnable)
            mainHandler.postDelayed(dismissRunnable, 28_000L)
        }
    }

    /**
     * 后台收到音视频来电：全屏遮罩 + 居中大尺寸来电卡片，提供「接听 / 拒绝」。
     * 锁屏/禁止悬浮窗时由高优先级来电通知 + 全屏提醒兜底。
     */
    fun showCallLarge(
        context: Context,
        callId: String,
        fromId: String,
        fromName: String,
        mode: String,
    ) {
        val app = context.applicationContext
        if (!canShowOverlay(app)) return
        mainHandler.post {
            if (!canShowOverlay(app)) return@post
            dismissInternal(immediate = true)
            val wm = app.getSystemService(WindowManager::class.java) ?: return@post
            val teal = Color.parseColor("#6FE3D2")
            val white = Color.parseColor("#FFFFFF")
            val isVideo = mode == "video"
            val root = FrameLayout(app).apply {
                setBackgroundColor(Color.parseColor("#D905080C"))
                layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
            }
            val card = LinearLayout(app).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(app, 24), dp(app, 26), dp(app, 24), dp(app, 24))
                background = gradientRounded(
                    app,
                    intArrayOf(Color.parseColor("#123A3F"), Color.parseColor("#07141A")),
                    radiusDp = 28,
                    strokeDp = 2,
                    strokeColor = Color.parseColor("#556FE3D2"),
                )
                elevation = dp(app, 24).toFloat()
                layoutParams = FrameLayout.LayoutParams(cardWidthPx(app), FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
            }
            card.addView(label(app, if (isVideo) "视频来电" else "语音来电", 13f, teal, bold = true).apply {
                gravity = Gravity.CENTER
                background = rounded(app, Color.parseColor("#1AFFFFFF"), 20)
                setPadding(dp(app, 14), dp(app, 6), dp(app, 14), dp(app, 6))
            })
            val initial = fromName.trim().take(1).ifBlank { "同" }
            card.addView(label(app, initial, 34f, white, bold = true).apply {
                gravity = Gravity.CENTER
                background = gradientRounded(
                    app,
                    intArrayOf(Color.parseColor("#2C7A70"), Color.parseColor("#14504C")),
                    radiusDp = 46,
                    strokeDp = 2,
                    strokeColor = Color.parseColor("#806FE3D2"),
                )
                layoutParams = LinearLayout.LayoutParams(dp(app, 92), dp(app, 92)).apply { topMargin = dp(app, 18) }
            })
            card.addView(label(app, fromName.ifBlank { "同事" }, 24f, white, bold = true).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(app, 14), 0, 0)
            })
            card.addView(label(app, if (isVideo) "邀请你进行视频通话" else "邀请你进行语音通话", 14f, Color.parseColor("#B8D9D2")).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(app, 6), 0, 0)
            })
            card.addView(label(app, "接听后将进入维科办公加密通话", 12f, Color.parseColor("#7FA8A1")).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(app, 6), 0, 0)
            })
            val actions = LinearLayout(app).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = dp(app, 22)
                }
            }
            val decline = label(app, "拒绝", 16f, white, bold = true).apply {
                gravity = Gravity.CENTER
                background = rounded(app, Color.parseColor("#E5484D"), 16)
                layoutParams = LinearLayout.LayoutParams(0, dp(app, 54), 1f).apply { rightMargin = dp(app, 6) }
                setOnClickListener {
                    runCatching {
                        val container = (app as? org.wepo2021.office.WepoApplication)?.container
                        container?.workspace?.sendCallSignal("call:reject", fromId, callId, mode)
                    }
                    org.wepo2021.office.core.notify.IncomingCallBus.clear(callId)
                    org.wepo2021.office.core.notify.CallActionBus.consume()
                    dismissInternal(true)
                }
            }
            val accept = label(app, "接听", 16f, white, bold = true).apply {
                gravity = Gravity.CENTER
                background = rounded(app, Color.parseColor("#22B573"), 16)
                layoutParams = LinearLayout.LayoutParams(0, dp(app, 54), 1f).apply { leftMargin = dp(app, 6) }
                setOnClickListener {
                    org.wepo2021.office.core.notify.CallActionBus.post(
                        org.wepo2021.office.core.notify.CallActionBus.Action(
                            accept = true,
                            callId = callId,
                            fromId = fromId,
                            fromName = fromName,
                            mode = mode,
                        ),
                    )
                    // 关键顺序：必须先借「仍可见的悬浮窗」拉起 MainActivity，再关闭悬浮卡片。
                    // Android 10+ 后台启动 Activity 限制下，持有 SYSTEM_ALERT_WINDOW 的应用只有当前存在可见悬浮窗
                    // 才被允许从后台启动界面；先 dismiss 再 startActivity 会被系统静默拦截，表现为点接听后回不到通话页。
                    openApp(app, null)
                    dismissInternal()
                }
            }
            actions.addView(decline)
            actions.addView(accept)
            card.addView(actions)
            // 点击卡片空白处：打开 App 显示全屏来电界面（同样先拉起界面再关闭悬浮窗）
            card.setOnClickListener {
                openApp(app, null)
                dismissInternal()
            }
            root.addView(card)
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT,
            )
            val added = runCatching { wm.addView(root, params); true }.getOrDefault(false)
            if (!added) return@post
            appContext = app
            currentView = root
            callNotificationId = callId
            // 来电悬浮卡片：循环播放来电铃声 + 持续振动（与全屏来电界面一致的听感/触感）
            runCatching { org.wepo2021.office.navigation.CallTones.startIncoming(app) }
            runCatching {
                val v = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    (app.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? android.os.VibratorManager)?.defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    app.getSystemService(Context.VIBRATOR_SERVICE) as? android.os.Vibrator
                }
                v?.vibrate(android.os.VibrationEffect.createWaveform(longArrayOf(0, 900, 600, 900, 600), 0))
                callVibrator = v
            }
            root.alpha = 0f
            root.animate().alpha(1f).setDuration(220L).start()
            // 来电卡片持续展示直到用户接听/拒绝或 35 秒超时（与原生来电等待上限一致）
            mainHandler.removeCallbacks(dismissRunnable)
            mainHandler.postDelayed(dismissRunnable, 35_000L)
        }
    }

    private fun show(context: Context, title: String, body: String, link: String?, alert: (Context) -> Unit = {}) {
        val app = context.applicationContext
        if (!Settings.canDrawOverlays(app)) return
        // 应用自身在前台时绝不挂系统级悬浮窗（避免部分系统弹出「发现有应用运行在应用上，是否允许」的提示）
        val lifecycle = androidx.lifecycle.ProcessLifecycleOwner.get().lifecycle
        if (lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) return
        mainHandler.post {
            if (lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) return@post
            dismissInternal()
            val wm = app.getSystemService(WindowManager::class.java) ?: return@post
            val view = buildView(app, title, body, link)
            // 液态玻璃横幅：宽度为屏幕宽度的 2/3（下限 240dp）、水平居中，手机/平板/横屏都更醒目；
            // 不做背景模糊（不设 FLAG_BLUR_BEHIND），后方内容保持清晰、用户可正常阅读与操作；
            // FLAG_NOT_TOUCH_MODAL 让横幅区域外的触摸直接穿透到后方应用
            val screenWidth = app.resources.displayMetrics.widthPixels
            val bannerWidth = (screenWidth * 2 / 3).coerceAtLeast(dp(app, 240))
            val params = WindowManager.LayoutParams(
                bannerWidth,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                x = 0
                y = statusBarHeight(app) + dp(app, 4)
            }
            var added = runCatching { wm.addView(view, params); true }.getOrDefault(false)
            if (!added) {
                // 个别 ROM 对 FLAG_LAYOUT_NO_LIMITS 兼容性差：退回常规布局参数重试一次，提升横幅显示成功率
                @Suppress("DEPRECATION")
                params.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                added = runCatching { wm.addView(view, params); true }.getOrDefault(false)
            }
            if (!added) return@post
            // 悬浮横幅展示成功时同步播放提示音与振动（应用外通知不再依赖系统通知渠道是否静音）
            runCatching { alert(app) }
            appContext = app
            currentView = view
            view.alpha = 0f
            view.translationY = -dp(app, 90).toFloat()
            view.scaleX = 0.94f
            view.scaleY = 0.94f
            view.animate()
                .alpha(1f)
                .translationY(0f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(260L)
                .setInterpolator(android.view.animation.DecelerateInterpolator())
                .start()
            mainHandler.removeCallbacks(dismissRunnable)
            mainHandler.postDelayed(dismissRunnable, AUTO_DISMISS_MS)
        }
    }

    fun dismiss() {
        mainHandler.post {
            mainHandler.removeCallbacks(dismissRunnable)
            dismissInternal()
        }
    }

    /** 立即移除悬浮窗（不做退场动画）：应用回到前台或即将打开自身页面时调用，避免悬浮窗盖在自己应用上。 */
    fun dismissNow() {
        mainHandler.post {
            mainHandler.removeCallbacks(dismissRunnable)
            // 应用回到前台时保留可能由前台来电界面接管的铃声，避免把正在响的来电铃声误停
            dismissInternal(immediate = true, stopCallTone = false)
        }
    }

    private var callVibrator: android.os.Vibrator? = null
    /** 当前展示中的后台来电卡片对应的 callId：关闭卡片（接听/拒绝/超时）时一并撤掉系统来电通知。 */
    private var callNotificationId: String? = null

    private fun dismissInternal(immediate: Boolean = false, stopCallTone: Boolean = true) {
        runCatching { pulseAnimator?.cancel() }
        runCatching { pulseAnimatorY?.cancel() }
        pulseAnimator = null
        pulseAnimatorY = null
        runCatching { callVibrator?.cancel() }
        callVibrator = null
        val callIdToCancel = callNotificationId
        callNotificationId = null
        if (stopCallTone) {
            runCatching { org.wepo2021.office.navigation.CallTones.stopIncoming() }
        }
        appContext?.let { ctx ->
            if (callIdToCancel != null) runCatching { WepoNotifications.cancelCall(ctx, callIdToCancel) }
        }
        val app = appContext ?: return
        val view = currentView ?: return
        currentView = null
        val wm = app.getSystemService(WindowManager::class.java)
        if (wm == null) {
            appContext = null
            return
        }
        if (immediate) {
            runCatching { view.animate().cancel() }
            runCatching { wm.removeViewImmediate(view) }
            appContext = null
            return
        }
        view.animate()
            .alpha(0f)
            .translationY(-dp(app, 70).toFloat())
            .setDuration(180L)
            .setListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    runCatching { wm.removeViewImmediate(view) }
                    if (currentView == null) appContext = null
                }
            })
            .start()
    }

    private fun buildView(context: Context, title: String, body: String, link: String?): View {
        // 浅色液态玻璃横幅（高辨识度）：半透明米白玻璃渐变 + 白色高光描边 + 阴影；
        // 左侧使用维科生态协会官方 Logo，品牌行写明「维科办公 · WEPO」，一眼识别发送方 App；
        // 不做背景模糊，不遮挡也不影响后方内容操作；宽 2/3 居中，手机/平板/横屏都清晰醒目
        val root = FrameLayout(context).apply {
            setPadding(dp(context, 5), dp(context, 2), dp(context, 5), dp(context, 6))
            clipChildren = false
            setBackgroundColor(Color.TRANSPARENT)
        }
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(context, 12), dp(context, 10), dp(context, 8), dp(context, 11))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(
                    Color.parseColor("#F2FEFCF6"), // 左上：玻璃高光米白
                    Color.parseColor("#EDF4EFE2"), // 中部：暖米纸玻璃
                    Color.parseColor("#E6EAE2CE"), // 右下：浅沙透光
                ),
            ).apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dpF(context, 22f)
                setStroke(dp(context, 1).coerceAtLeast(1), Color.parseColor("#F2FFFFFF"))
            }
            elevation = dp(context, 14).toFloat()
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
            )
        }

        // 官方 Logo（维科生态协会 WEPO 透明底 PNG）
        val logo = ImageView(context).apply {
            setImageResource(DsR.drawable.wepo_logo)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "维科办公"
            layoutParams = LinearLayout.LayoutParams(dp(context, 46), dp(context, 46)).apply {
                rightMargin = dp(context, 10)
            }
        }
        card.addView(logo)

        val texts = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = dp(context, 4)
            }
        }
        // 品牌行：维科办公 · WEPO（明确标识消息来自哪个 App）
        val brandRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        brandRow.addView(TextView(context).apply {
            text = "维科办公"
            setTextColor(Color.parseColor("#2A483A"))
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            includeFontPadding = false
        })
        brandRow.addView(TextView(context).apply {
            text = " · WEPO"
            setTextColor(Color.parseColor("#9C8A5E"))
            textSize = 10f
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.08f
            includeFontPadding = false
        })
        texts.addView(brandRow)

        val titleView = TextView(context).apply {
            text = title
            setTextColor(Color.parseColor("#1B2A24"))
            textSize = 14.5f
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            includeFontPadding = false
            setPadding(0, dp(context, 3), 0, 0)
        }
        val bodyView = TextView(context).apply {
            text = body
            setTextColor(Color.parseColor("#4D6056"))
            textSize = 11.5f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            includeFontPadding = false
            setPadding(0, dp(context, 2), 0, 0)
        }
        texts.addView(titleView)
        texts.addView(bodyView)
        card.addView(texts)

        val close = TextView(context).apply {
            text = "×"
            setTextColor(Color.parseColor("#7C8D83"))
            textSize = 18f
            gravity = Gravity.CENTER
            setPadding(dp(context, 8), dp(context, 4), dp(context, 8), dp(context, 4))
            setOnClickListener {
                mainHandler.removeCallbacks(dismissRunnable)
                dismissInternal()
            }
        }
        card.addView(close)

        card.setOnClickListener {
            openApp(context, link)
            mainHandler.removeCallbacks(dismissRunnable)
            dismissInternal()
        }
        root.addView(card)
        return root
    }

    /**
     * 启动 MainActivity（必须在移除悬浮窗之前调用）：
     * 保持悬浮窗可见时 startActivity 才能命中「当前有可见悬浮窗」的后台启动豁免，
     * 否则 Android 10+ 会静默拦截后台启动 Activity。调用方负责随后 dismissInternal() 收起悬浮窗。
     */
    private fun openApp(context: Context, link: String?) {
        runCatching {
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                if (!link.isNullOrBlank()) putExtra(WepoNotifications.EXTRA_LINK, link)
            }
            context.startActivity(intent)
        }
    }

    private fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()

    private fun statusBarHeight(context: Context): Int {
        val res = context.resources
        val id = res.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) res.getDimensionPixelSize(id) else dp(context, 28)
    }
}
