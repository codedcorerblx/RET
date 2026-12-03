package com.rbxevents.tracker

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/** Home-screen widget: who's in an event right now + newest game. Text is cached in prefs by [Repo]. */
class EventWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        ids.forEach { mgr.updateAppWidget(it, build(ctx)) }
    }

    companion object {
        fun build(ctx: Context): RemoteViews {
            val p = ctx.getSharedPreferences("rbx_events", Context.MODE_PRIVATE)
            val rv = RemoteViews(ctx.packageName, R.layout.widget_event)
            rv.setTextViewText(R.id.w_live, p.getString("w_live", "Open Event Tracker to load"))
            rv.setTextViewText(R.id.w_new, p.getString("w_new", ""))
            rv.setOnClickPendingIntent(
                R.id.w_root,
                PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            )
            return rv
        }

        fun refresh(ctx: Context) {
            val m = AppWidgetManager.getInstance(ctx)
            val ids = m.getAppWidgetIds(ComponentName(ctx, EventWidget::class.java))
            ids.forEach { m.updateAppWidget(it, build(ctx)) }
        }
    }
}
