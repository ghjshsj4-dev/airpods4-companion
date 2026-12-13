package com.vinay.airpods4

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

class AirPodsWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        updateAll(ctx, AirPodsMonitorService.latestState)
    }

    companion object {
        fun updateAll(ctx: Context, s: AirPodsState?) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, AirPodsWidgetProvider::class.java))
            if (ids.isEmpty()) return
            val pi = PendingIntent.getActivity(
                ctx, 2, Intent(ctx, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val fmt = { p: Int, c: Boolean -> if (p < 0) "--" else "${if (c) "⚡" else ""}$p%" }
            for (id in ids) {
                val views = RemoteViews(ctx.packageName, R.layout.widget_airpods).apply {
                    setOnClickPendingIntent(R.id.widget_root, pi)
                    setTextViewText(R.id.widget_title, if (s == null) "Vinay's AirPods 4" else "Vinay's ${s.modelName}")
                    setTextViewText(R.id.widget_left, "L: ${if (s == null) "--" else fmt(s.leftBattery, s.leftCharging)}")
                    setTextViewText(R.id.widget_right, "R: ${if (s == null) "--" else fmt(s.rightBattery, s.rightCharging)}")
                    setTextViewText(R.id.widget_case, "Case: ${if (s == null) "--" else fmt(s.caseBattery, s.caseCharging)}")
                }
                mgr.updateAppWidget(id, views)
            }
        }
    }
}
