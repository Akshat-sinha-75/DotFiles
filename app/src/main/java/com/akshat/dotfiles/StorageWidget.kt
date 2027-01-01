package com.akshat.dotfiles

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.StatFs
import android.text.format.Formatter
import android.widget.RemoteViews

class StorageWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        manager.updateAppWidget(ids, render(context))
    }

    fun render(context: Context): RemoteViews {
        val stats = StatFs(context.filesDir.path)
        val free = stats.availableBytes
        val used = (16 - 16 * free / stats.totalBytes.coerceAtLeast(1)).toInt().coerceIn(0, 16)
        val views = RemoteViews(context.packageName, R.layout.widget)
        views.setTextViewText(R.id.widget_dots, "●".repeat(used) + "○".repeat(16 - used))
        views.setTextViewText(R.id.widget_space, Formatter.formatFileSize(context, free) + " available")
        views.setOnClickPendingIntent(R.id.widget_root, PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java).apply {
                action = Intent.ACTION_MAIN
                addCategory(Intent.CATEGORY_LAUNCHER)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        return views
    }
}
