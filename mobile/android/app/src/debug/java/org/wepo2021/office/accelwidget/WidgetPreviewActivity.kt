package org.wepo2021.office.accelwidget

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/** 仅 debug：以真实 RemoteViews 渲染桌面卡片，指定 dp 尺寸用于模拟器视觉走查。 */
class WidgetPreviewActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val w = intent?.getIntExtra("w", 370) ?: 370
        val h = intent?.getIntExtra("h", 270) ?: 270
        val real = intent?.getBooleanExtra("real", false) ?: false
        if (intent?.getBooleanExtra("pin", false) == true) {
            runCatching {
                val mgr = android.appwidget.AppWidgetManager.getInstance(this)
                mgr.requestPinAppWidget(
                    android.content.ComponentName(this, WepoCardWidgetProvider::class.java),
                    null,
                    null,
                )
            }
        }
        val data = if (real) WepoCardWidgets.collectData(this) else WepoCardWidgets.demoData()
        val density = resources.displayMetrics.density
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(Color.parseColor("#233A30"))
            setPadding(dp(12), dp(34), dp(12), dp(12))
        }
        root.addView(TextView(this).apply {
            text = "维科办公桌面卡片预览 · ${w}×${h}dp · ${if (real) "真实数据" else "示例数据"}"
            setTextColor(Color.parseColor("#F4EFDF"))
            textSize = 12f
            setPadding(0, 0, 0, dp(10))
        })
        val container = FrameLayout(this)
        val lp = LinearLayout.LayoutParams(dp(w), dp(h))
        root.addView(container, lp)
        val views = WepoCardWidgets.buildViews(this, w, h, data)
        val inflated = views.apply(this, container)
        container.addView(
            inflated,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
        )
        setContentView(root)
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()
}
