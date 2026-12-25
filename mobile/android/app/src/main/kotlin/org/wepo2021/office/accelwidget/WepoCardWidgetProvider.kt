package org.wepo2021.office.accelwidget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle

/** 「维科办公」智能桌面卡片（待办 / 加速 / 信息 / 图表，自适应尺寸）。 */
class WepoCardWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        appWidgetIds.forEach { WepoCardWidgets.bind(context, appWidgetManager, it) }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) {
        WepoCardWidgets.bind(context, appWidgetManager, appWidgetId)
    }

    override fun onEnabled(context: Context) {
        WepoCardWidgets.updateAll(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            AccelWidgetProvider.ACTION_ACCEL_CHANGED -> WepoCardWidgets.requestUpdate(context)
            Intent.ACTION_TIME_TICK, Intent.ACTION_TIME_CHANGED -> WepoCardWidgets.requestUpdate(context)
        }
    }
}
