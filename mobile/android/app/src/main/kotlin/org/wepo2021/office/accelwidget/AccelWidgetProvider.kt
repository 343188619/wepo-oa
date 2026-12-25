package org.wepo2021.office.accelwidget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle

/** 全球加速桌面小组件（依据参考 AccelWidgetProvider / WepoWidgets 移植）。 */
class AccelWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        appWidgetIds.forEach { AccelWidgets.bindAccel(context, appWidgetManager, it) }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) {
        AccelWidgets.bindAccel(context, appWidgetManager, appWidgetId)
    }

    override fun onEnabled(context: Context) {
        AccelWidgets.updateAll(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_ACCEL_CHANGED) {
            AccelWidgets.updateAll(context)
        }
    }

    companion object {
        const val ACTION_ACCEL_CHANGED = "org.wepo2021.office.action.ACCEL_STATE_CHANGED"
    }
}
